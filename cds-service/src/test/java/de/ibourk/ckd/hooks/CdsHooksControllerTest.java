package de.ibourk.ckd.hooks;

import static de.ibourk.ckd.fhir.EgfrBundles.bundle;
import static de.ibourk.ckd.fhir.EgfrBundles.egfr;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

    private static final String SERVICE = "/cds-services/ckd-egfr";

    @Autowired
    private MockMvc mvc;

    /** A patient-view call as an EHR sends it; context and fhirServer are not used by the service. */
    private static String hookCall(String hook, String prefetch) {
        return """
                {
                  "hook": "%s",
                  "hookInstance": "d1577c69-dfbe-44ad-ba6d-3e05e953b2ea",
                  "fhirServer": "https://ehr.example/fhir",
                  "context": { "userId": "Practitioner/1", "patientId": "1288992" },
                  "prefetch": %s
                }
                """.formatted(hook, prefetch);
    }

    private ResultActions call(String body) throws Exception {
        return mvc.perform(post(SERVICE).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void discoveryDescribesTheService() throws Exception {
        mvc.perform(get("/cds-services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services", hasSize(1)))
                .andExpect(jsonPath("$.services[0].id").value("ckd-egfr"))
                .andExpect(jsonPath("$.services[0].hook").value("patient-view"))
                .andExpect(jsonPath("$.services[0].prefetch.egfr").value(
                        "Observation?patient={{context.patientId}}&code=http://loinc.org|98979-8,"
                                + "http://loinc.org|62238-1,http://loinc.org|33914-3&_sort=-date&_count=50"));
    }

    @Test
    void returnsACardForChronicReducedEgfr() throws Exception {
        String prefetch = "{\"egfr\": " + bundle(egfr(41, "2026-04-01"), egfr(48, "2025-12-01")) + "}";

        call(hookCall("patient-view", prefetch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(1)))
                .andExpect(jsonPath("$.cards[0].indicator").value("warning"))
                .andExpect(jsonPath("$.cards[0].summary", containsString("G3b")))
                .andExpect(jsonPath("$.cards[0].links[0].type").value("smart"))
                .andExpect(jsonPath("$.cards[0].links[0].url").value("https://app.example/launch.html"));
    }

    @Test
    void returnsNoCardsForNormalEgfrOrNoResults() throws Exception {
        call(hookCall("patient-view", "{\"egfr\": " + bundle(egfr(95, "2026-04-01")) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(0)));
        call(hookCall("patient-view", "{\"egfr\": " + bundle() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards", hasSize(0)));
    }

    @Test
    void requiresThePrefetch() throws Exception {
        call(hookCall("patient-view", "{}")).andExpect(status().isPreconditionFailed());
        call(hookCall("patient-view", "{\"egfr\": null}")).andExpect(status().isPreconditionFailed());
    }

    @Test
    void rejectsOtherHooksAndInvalidPrefetch() throws Exception {
        call(hookCall("order-sign", "{\"egfr\": " + bundle() + "}")).andExpect(status().isBadRequest());
        call(hookCall("patient-view", "{\"egfr\": {\"resourceType\": \"Patient\"}}")).andExpect(status().isBadRequest());
    }

    @Test
    void allowsCallsFromBrowserBasedEhrs() throws Exception {
        mvc.perform(options(SERVICE)
                        .header("Origin", "https://sandbox.cds-hooks.org")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "*"));
    }
}
