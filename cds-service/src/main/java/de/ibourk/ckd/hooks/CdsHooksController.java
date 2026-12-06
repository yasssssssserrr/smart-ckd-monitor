package de.ibourk.ckd.hooks;

import ca.uhn.fhir.parser.DataFormatException;
import de.ibourk.ckd.CkdProperties;
import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import de.ibourk.ckd.domain.Reading;
import de.ibourk.ckd.domain.RenalDosing;
import de.ibourk.ckd.fhir.DraftOrders;
import de.ibourk.ckd.fhir.DraftOrders.DraftMedication;
import de.ibourk.ckd.fhir.LabObservations;
import de.ibourk.ckd.fhir.LabTest;
import de.ibourk.ckd.hooks.CdsHooksApi.Card;
import de.ibourk.ckd.hooks.CdsHooksApi.CardsResponse;
import de.ibourk.ckd.hooks.CdsHooksApi.Discovery;
import de.ibourk.ckd.hooks.CdsHooksApi.HookRequest;
import de.ibourk.ckd.hooks.CdsHooksApi.Service;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/**
 * CDS Hooks endpoints. The service works on prefetched data only and never calls the EHR's FHIR server: following
 * the {@code fhirServer} URL of an unauthenticated request would let any caller direct its requests (SSRF).
 */
@RestController
@RequestMapping("/cds-services")
@CrossOrigin // browser-based EHRs, such as the CDS Hooks sandbox, call the service from the browser
public class CdsHooksController {

    static final String CKD_SERVICE = "ckd-egfr";
    static final String MEDICATION_SERVICE = "ckd-medication-check";
    static final String PATIENT_VIEW = "patient-view";
    static final String ORDER_SELECT = "order-select";
    static final String EGFR = "egfr";
    static final String UACR = "uacr";

    private final CkdCards cards;

    public CdsHooksController(CkdProperties properties) {
        this.cards = new CkdCards(properties.appLaunchUrl());
    }

    @GetMapping
    public Discovery discovery() {
        return new Discovery(List.of(
                new Service(PATIENT_VIEW, CKD_SERVICE, "CKD check (eGFR and UACR)",
                        "Stages chronic kidney disease from eGFR and albuminuria on the KDIGO 2024 heat map,"
                                + " and proposes the orders to confirm or follow up",
                        Map.of(EGFR, LabTest.EGFR.prefetchQuery(), UACR, LabTest.UACR.prefetchQuery())),
                new Service(ORDER_SELECT, MEDICATION_SERVICE, "Renal dosing check",
                        "Flags metformin and NSAID orders that the latest eGFR rules out or limits",
                        Map.of(EGFR, LabTest.EGFR.prefetchQuery()))));
    }

    @PostMapping("/" + CKD_SERVICE)
    public CardsResponse patientView(@RequestBody HookRequest request) {
        requireHook(request, PATIENT_VIEW);
        String patientId = requiredText(request, "patientId");
        List<Reading> egfr = readings(request, EGFR, LabTest.EGFR);
        List<Reading> uacr = readings(request, UACR, LabTest.UACR);
        boolean truncated = truncated(request, EGFR) || truncated(request, UACR);
        return new CardsResponse(KidneyFunctionAssessment.of(egfr, uacr)
                .flatMap(assessment -> cards.cardFor(assessment, patientId, truncated))
                .stream().toList());
    }

    @PostMapping("/" + MEDICATION_SERVICE)
    public CardsResponse orderSelect(@RequestBody HookRequest request) {
        requireHook(request, ORDER_SELECT);
        List<DraftMedication> selected = selectedMedications(request);
        Reading latestEgfr = readings(request, EGFR, LabTest.EGFR).stream()
                .max(Comparator.comparing(Reading::date))
                .orElse(null);
        if (latestEgfr == null) {
            return new CardsResponse(List.of());
        }
        List<Card> found = new ArrayList<>();
        for (DraftMedication medication : selected) {
            RenalDosing.check(medication.medication(), latestEgfr)
                    .ifPresent(alert -> found.add(cards.medicationCard(alert, medication)));
        }
        return new CardsResponse(found);
    }

    private static void requireHook(HookRequest request, String hook) {
        if (!hook.equals(request.hook())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This service handles the " + hook + " hook");
        }
    }

    private static JsonNode context(HookRequest request, String field) {
        JsonNode value = request.context() == null ? null : request.context().get(field);
        if (value == null || value.isNull()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Context '" + field + "' is required");
        }
        return value;
    }

    private static String requiredText(HookRequest request, String field) {
        JsonNode value = context(request, field);
        if (!value.isString() || value.asString().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Context '" + field + "' must be a string");
        }
        return value.asString();
    }

    private static List<DraftMedication> selectedMedications(HookRequest request) {
        JsonNode selections = context(request, "selections");
        JsonNode draftOrders = context(request, "draftOrders");
        if (!selections.isArray()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Context 'selections' must be an array");
        }
        List<String> selected = new ArrayList<>();
        selections.forEach(selection -> selected.add(selection.asString()));
        try {
            return DraftOrders.selectedMedications(draftOrders.toString(), selected);
        } catch (DataFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Context 'draftOrders' is not a FHIR R4 Bundle");
        }
    }

    /** The service cannot page: it never calls the EHR, so a cut-short prefetch is reported, not completed. */
    private static boolean truncated(HookRequest request, String key) {
        try {
            return LabObservations.truncated(request.prefetch().get(key).toString());
        } catch (DataFormatException e) {
            return false; // readings() has already answered 400 for this
        }
    }

    private static List<Reading> readings(HookRequest request, String key, LabTest test) {
        JsonNode bundle = request.prefetch() == null ? null : request.prefetch().get(key);
        if (bundle == null || bundle.isNull()) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "Prefetch '" + key + "' is required");
        }
        try {
            return LabObservations.readings(bundle.toString(), test);
        } catch (DataFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prefetch '" + key + "' is not a FHIR R4 Bundle");
        }
    }
}
