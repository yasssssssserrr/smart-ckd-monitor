package de.ibourk.ckd.hooks;

import ca.uhn.fhir.parser.DataFormatException;
import de.ibourk.ckd.CkdProperties;
import de.ibourk.ckd.domain.EgfrReading;
import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import de.ibourk.ckd.fhir.EgfrObservations;
import de.ibourk.ckd.hooks.CdsHooksApi.CardsResponse;
import de.ibourk.ckd.hooks.CdsHooksApi.Discovery;
import de.ibourk.ckd.hooks.CdsHooksApi.HookRequest;
import de.ibourk.ckd.hooks.CdsHooksApi.Service;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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

    static final String SERVICE_ID = "ckd-egfr";
    static final String HOOK = "patient-view";
    static final String PREFETCH_KEY = "egfr";
    static final String PREFETCH_QUERY = "Observation?patient={{context.patientId}}&code="
            + EgfrObservations.LOINC_CODES.stream()
                    .map(code -> EgfrObservations.LOINC + "|" + code)
                    .collect(Collectors.joining(","))
            + "&_sort=-date&_count=50";

    private final CkdCards cards;

    public CdsHooksController(CkdProperties properties) {
        this.cards = new CkdCards(properties.appLaunchUrl());
    }

    @GetMapping
    public Discovery discovery() {
        return new Discovery(List.of(new Service(
                HOOK,
                SERVICE_ID,
                "CKD check (eGFR)",
                "Flags reduced kidney function and chronic kidney disease from eGFR results (KDIGO 2024)",
                Map.of(PREFETCH_KEY, PREFETCH_QUERY))));
    }

    @PostMapping("/" + SERVICE_ID)
    public CardsResponse patientView(@RequestBody HookRequest request) {
        if (!HOOK.equals(request.hook())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This service handles the " + HOOK + " hook");
        }
        JsonNode bundle = request.prefetch() == null ? null : request.prefetch().get(PREFETCH_KEY);
        if (bundle == null || bundle.isNull()) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "Prefetch '" + PREFETCH_KEY + "' is required");
        }
        List<EgfrReading> readings;
        try {
            readings = EgfrObservations.fromBundle(bundle.toString());
        } catch (DataFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prefetch '" + PREFETCH_KEY + "' is not a FHIR R4 Bundle");
        }
        return new CardsResponse(KidneyFunctionAssessment.of(readings).flatMap(cards::cardFor).stream().toList());
    }
}
