package de.ibourk.ckd.hooks;

import static de.ibourk.ckd.fhir.TestBundles.bundle;
import static de.ibourk.ckd.fhir.TestBundles.egfr;
import static de.ibourk.ckd.fhir.TestBundles.medicationOrder;
import static de.ibourk.ckd.fhir.TestBundles.uacr;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.MedicationRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "ckd.app-launch-url=https://app.example/launch.html")
@AutoConfigureMockMvc
class CdsHooksControllerTest {

    private static final String CKD = "/cds-services/ckd-egfr";
    private static final String MEDICATION = "/cds-services/ckd-medication-check";
    private static final String NO_UACR = bundle();

    @Autowired
    private MockMvc mvc;

    /** A patient-view call as an EHR sends it; fhirServer is not used by the service. */
    private static String patientView(String egfr, String uacr) {
        return """
                {
                  "hook": "patient-view",
                  "hookInstance": "d1577c69-dfbe-44ad-ba6d-3e05e953b2ea",
                  "fhirServer": "https://ehr.example/fhir",
                  "context": { "userId": "Practitioner/1", "patientId": "1288992" },
                  "prefetch": { "egfr": %s, "uacr": %s }
                }
                """.formatted(egfr, uacr);
    }

    private static String orderSelect(String selections, String draftOrders, String egfr) {
        return """
                {
                  "hook": "order-select",
                  "hookInstance": "2b1c1a0e-7d0f-4a52-a2a8-2d1a2b0f0c11",
                  "context": { "userId": "Practitioner/1", "patientId": "1288992",
                               "selections": %s, "draftOrders": %s },
                  "prefetch": { "egfr": %s }
                }
                """.formatted(selections, draftOrders, egfr);
    }

    private ResultActions call(String service, String body) throws Exception {
        return mvc.perform(post(service).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void discoveryDescribesBothServices() throws Exception {
        mvc.perform(get("/cds-services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services", hasSize(2)))
                .andExpect(jsonPath("$.services[0].id").value("ckd-egfr"))
                .andExpect(jsonPath("$.services[0].hook").value("patient-view"))
                .andExpect(jsonPath("$.services[0].prefetch.egfr").value(
                        "Observation?patient={{context.patientId}}&code=http://loinc.org|98979-8,"
                                + "http://loinc.org|62238-1,http://loinc.org|33914-3&_sort=-date&_count=50"))
                .andExpect(jsonPath("$.services[0].prefetch.uacr", containsString("9318-7")))
                .andExpect(jsonPath("$.services[1].id").value("ckd-medication-check"))
                .andExpect(jsonPath("$.services[1].hook").value("order-select"));
    }

    @Test
    void returnsAHeatMapCardWithSuggestions() throws Exception {
        String egfr = bundle(egfr(41, "2026-04-01"), egfr(48, "2025-12-01"));

        call(CKD, patientView(egfr, NO_UACR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(1)))
                .andExpect(jsonPath("$.cards[0].indicator").value("warning"))
                .andExpect(jsonPath("$.cards[0].summary").value("CKD G3b: high risk"))
                .andExpect(jsonPath("$.cards[0].selectionBehavior").value("any"))
                .andExpect(jsonPath("$.cards[0].suggestions[0].actions[0].type").value("create"))
                .andExpect(jsonPath("$.cards[0].suggestions[0].actions[0].resource.resourceType").value("ServiceRequest"))
                .andExpect(jsonPath("$.cards[0].suggestions[0].actions[0].resource.subject.reference")
                        .value("Patient/1288992"))
                .andExpect(jsonPath("$.cards[0].links[0].type").value("smart"))
                .andExpect(jsonPath("$.cards[0].links[0].url").value("https://app.example/launch.html"));
    }

    @Test
    void albuminuriaRaisesTheCard() throws Exception {
        String egfr = bundle(egfr(41, "2026-04-01"), egfr(48, "2025-12-01"));
        String uacr = bundle(uacr(150, "2026-04-01"));

        call(CKD, patientView(egfr, uacr))
                .andExpect(jsonPath("$.cards[0].indicator").value("critical"))
                .andExpect(jsonPath("$.cards[0].summary").value("CKD G3b A2: very high risk"))
                .andExpect(jsonPath("$.cards[0].suggestions").doesNotExist());
    }

    @Test
    void returnsNoCardsForNormalResultsOrNone() throws Exception {
        call(CKD, patientView(bundle(egfr(95, "2026-04-01")), bundle(uacr(8, "2026-04-01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(0)));
        call(CKD, patientView(bundle(), NO_UACR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(0)));
    }

    @Test
    void requiresBothPrefetches() throws Exception {
        call(CKD, patientView("null", NO_UACR)).andExpect(status().isPreconditionFailed());
        call(CKD, patientView(bundle(), "null")).andExpect(status().isPreconditionFailed());
    }

    @Test
    void rejectsOtherHooksInvalidPrefetchAndMissingPatient() throws Exception {
        call(CKD, patientView(bundle(), NO_UACR).replace("patient-view", "order-sign")).andExpect(status().isBadRequest());
        call(CKD, patientView("{\"resourceType\": \"Patient\"}", NO_UACR)).andExpect(status().isBadRequest());
        call(CKD, patientView(bundle(), NO_UACR).replace("\"patientId\": \"1288992\"", "\"patientId\": null"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void flagsASelectedNsaidAndOffersToRemoveIt() throws Exception {
        String drafts = bundle(medicationOrder("7", "Ibuprofen 400 mg tablet"), medicationOrder("8", "Paracetamol 500 mg"));

        call(MEDICATION, orderSelect("[\"MedicationRequest/7\"]", drafts, bundle(egfr(22, "2026-04-01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(1)))
                .andExpect(jsonPath("$.cards[0].indicator").value("critical"))
                .andExpect(jsonPath("$.cards[0].selectionBehavior").value("at-most-one"))
                .andExpect(jsonPath("$.cards[0].suggestions[0].actions[0].type").value("delete"))
                .andExpect(jsonPath("$.cards[0].suggestions[0].actions[0].resourceId").value("MedicationRequest/7"));
    }

    @Test
    void usesTheLatestEgfrForDosing() throws Exception {
        String drafts = bundle(medicationOrder("1", "Metformin 500 mg"));
        String egfr = bundle(egfr(70, "2025-01-01"), egfr(38, "2026-04-01"));

        call(MEDICATION, orderSelect("[\"MedicationRequest/1\"]", drafts, egfr))
                .andExpect(jsonPath("$.cards", hasSize(1)))
                .andExpect(jsonPath("$.cards[0].indicator").value("warning"))
                .andExpect(jsonPath("$.cards[0].summary", containsString("1000 mg/day")));
    }

    @Test
    void noMedicationCardsWithoutEgfrOrForOtherDrugs() throws Exception {
        String drafts = bundle(medicationOrder("1", "Metformin 500 mg"), medicationOrder("2", "Paracetamol 500 mg"));

        call(MEDICATION, orderSelect("[\"MedicationRequest/1\"]", drafts, bundle()))
                .andExpect(jsonPath("$.cards", hasSize(0)));
        call(MEDICATION, orderSelect("[\"MedicationRequest/2\"]", drafts, bundle(egfr(20, "2026-04-01"))))
                .andExpect(jsonPath("$.cards", hasSize(0)));
    }

    @Test
    void flagsACodedOrderWithoutTextAndSkipsATopicalOne() throws Exception {
        MedicationRequest coded = medicationOrder("1", null);
        coded.setMedication(new CodeableConcept(new Coding("http://www.whocc.no/atc", "M01AE02", null)));
        MedicationRequest gel = medicationOrder("2", null);
        gel.setMedication(new CodeableConcept(new Coding("http://www.nlm.nih.gov/research/umls/rxnorm", "3355", null)));
        gel.addDosageInstruction().setRoute(new CodeableConcept(new Coding("http://snomed.info/sct", "6064005", null)));

        call(MEDICATION, orderSelect("[\"MedicationRequest/1\", \"MedicationRequest/2\"]", bundle(coded, gel),
                bundle(egfr(40, "2026-04-01"))))
                .andExpect(jsonPath("$.cards", hasSize(1)))
                .andExpect(jsonPath("$.cards[0].indicator").value("warning"))
                .andExpect(jsonPath("$.cards[0].summary", containsString("Naproxen")));
    }

    @Test
    void orderSelectNeedsSelectionsAndDraftOrders() throws Exception {
        call(MEDICATION, orderSelect("\"MedicationRequest/1\"", bundle(), bundle())).andExpect(status().isBadRequest());
        call(MEDICATION, orderSelect("[]", "null", bundle())).andExpect(status().isBadRequest());
    }

    @Test
    void allowsCallsFromBrowserBasedEhrs() throws Exception {
        mvc.perform(options(CKD)
                        .header("Origin", "https://sandbox.cds-hooks.org")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "*"));
    }
}
