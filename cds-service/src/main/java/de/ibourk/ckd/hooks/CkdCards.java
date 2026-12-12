package de.ibourk.ckd.hooks;

import ca.uhn.fhir.context.FhirContext;
import de.ibourk.ckd.domain.AssessmentExplanation;
import de.ibourk.ckd.domain.CkdRisk;
import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import de.ibourk.ckd.domain.RenalDosing.DrugAlert;
import de.ibourk.ckd.domain.RenalDosing.Severity;
import de.ibourk.ckd.fhir.DraftOrders.DraftMedication;
import de.ibourk.ckd.fhir.LabTest;
import de.ibourk.ckd.hooks.CdsHooksApi.Action;
import de.ibourk.ckd.hooks.CdsHooksApi.Card;
import de.ibourk.ckd.hooks.CdsHooksApi.Link;
import de.ibourk.ckd.hooks.CdsHooksApi.Source;
import de.ibourk.ckd.hooks.CdsHooksApi.Suggestion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.ServiceRequest;

/** Turns assessments into CDS Hooks cards; results without a CKD marker get no card. */
public final class CkdCards {

    private static final Source SOURCE = new Source("SMART CKD Monitor (KDIGO 2024)");
    private static final String EGFR_UNIT = "mL/min/1.73 m²";
    private static final FhirContext FHIR = FhirContext.forR4Cached();

    private final Link appLink;

    public CkdCards(String appLaunchUrl) {
        this.appLink = new Link("Open CKD Monitor", appLaunchUrl, "smart");
    }

    /** The {@code patient-view} card, with orders to confirm or follow up on CKD as suggestions. */
    public Optional<Card> cardFor(KidneyFunctionAssessment assessment, String patientId) {
        return cardFor(assessment, patientId, false);
    }

    /** @param truncated the results sent were cut short, so an older marker may exist */
    public Optional<Card> cardFor(KidneyFunctionAssessment assessment, String patientId, boolean truncated) {
        if (!assessment.abnormal()) {
            return Optional.empty();
        }
        Orders orders = new Orders(patientId);
        String egfr = "eGFR " + format(assessment.latestEgfr().value()) + " " + EGFR_UNIT
                + " on " + assessment.latestEgfr().date();
        String uacr = assessment.albuminuriaMeasured()
                ? "UACR " + format(assessment.latestUacr().value()) + " mg/g on " + assessment.latestUacr().date()
                : "UACR not measured";
        String results = egfr + "; " + uacr + ".";

        if (!assessment.chronic()) {
            if (assessment.reduced()) {
                orders.add(orders.creatinine());
            }
            if (assessment.albuminuric() || !assessment.albuminuriaMeasured()) {
                orders.add(orders.uacr());
            }
            String marker = assessment.reduced() ? "Reduced eGFR (" + assessment.stage().label() + ")"
                    : "Albuminuria (" + assessment.albuminuria().label() + ")";
            return Optional.of(card(marker + ": repeat within 3 months to confirm CKD", "info",
                    results + (truncated
                            ? " The EHR sent only the newest results, so an older marker may exist: check the full history."
                            : " CKD requires a marker that lasts more than 3 months (KDIGO 2024)."), orders));
        }

        CkdRisk risk = assessment.risk();
        String category = assessment.stage().label()
                + (assessment.albuminuriaMeasured() ? " " + assessment.albuminuria().label() : "");
        StringBuilder detail = new StringBuilder(results)
                .append(" Chronic kidney disease, ").append(category)
                .append(": ").append(risk.label()).append(" risk on the KDIGO 2024 heat map.");
        if (!assessment.albuminuriaMeasured()) {
            detail.append(" Without a UACR the risk is the lowest the eGFR allows: order one to complete staging.");
            orders.add(orders.uacr());
        }
        if (assessment.referralIndicated()) {
            detail.append(" Consider referral to nephrology (eGFR below 30 or UACR above 300 mg/g).");
            orders.add(orders.nephrologyReferral());
        }
        detail.append(howDecided(assessment, truncated));
        return Optional.of(card("CKD " + category + ": " + risk.label() + " risk", indicator(risk),
                detail.toString(), orders));
    }

    /** The rule trace as a Markdown list; CDS Hooks renders {@code detail} as Markdown. */
    private static String howDecided(KidneyFunctionAssessment assessment, boolean truncated) {
        return "\n\n**How this was decided**\n\n- "
                + String.join("\n- ", AssessmentExplanation.steps(assessment, truncated));
    }

    /** The {@code order-select} card for a selected medication; a critical one offers to remove the draft order. */
    public Card medicationCard(DrugAlert alert, DraftMedication medication) {
        List<Suggestion> suggestions = alert.severity() == Severity.CRITICAL
                ? List.of(new Suggestion("Remove " + medication.name(), List.of(
                        Action.delete("Remove the draft order for " + medication.name(), medication.reference()))))
                : List.of();
        return new Card(alert.summary(), alert.severity() == Severity.CRITICAL ? "critical" : "warning",
                alert.detail(), SOURCE, suggestions.isEmpty() ? null : suggestions,
                suggestions.isEmpty() ? null : "at-most-one", List.of(appLink));
    }

    private Card card(String summary, String indicator, String detail, Orders orders) {
        List<Suggestion> suggestions = orders.suggestions();
        return new Card(summary, indicator, detail, SOURCE, suggestions.isEmpty() ? null : suggestions,
                suggestions.isEmpty() ? null : "any", List.of(appLink));
    }

    private static String indicator(CkdRisk risk) {
        return switch (risk) {
            case LOW, MODERATE -> "info";
            case HIGH -> "warning";
            case VERY_HIGH -> "critical";
        };
    }

    /** Cut (not rounded) to one decimal, so the shown value never crosses a stage boundary: 59.96 → "59.9". */
    static String format(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    /** Proposed ServiceRequests for one patient; the clinician accepts them in the EHR. */
    private static final class Orders {

        private final String patientId;
        private final List<Suggestion> suggestions = new ArrayList<>();

        Orders(String patientId) {
            this.patientId = patientId;
        }

        void add(Suggestion suggestion) {
            suggestions.add(suggestion);
        }

        List<Suggestion> suggestions() {
            return List.copyOf(suggestions);
        }

        Suggestion uacr() {
            return order("Order urine albumin-to-creatinine ratio",
                    new Coding(LabTest.LOINC, "9318-7", "Albumin/Creatinine [Mass Ratio] in Urine"));
        }

        Suggestion creatinine() {
            return order("Order serum creatinine (repeat eGFR)",
                    new Coding(LabTest.LOINC, "2160-0", "Creatinine [Mass/volume] in Serum or Plasma"));
        }

        Suggestion nephrologyReferral() {
            ServiceRequest referral = request(new CodeableConcept().setText("Referral to nephrology"));
            return new Suggestion("Refer to nephrology",
                    List.of(Action.create("Draft a referral to nephrology", encode(referral))));
        }

        private Suggestion order(String label, Coding test) {
            ServiceRequest order = request(new CodeableConcept(test).setText(test.getDisplay()));
            return new Suggestion(label, List.of(Action.create("Draft order: " + test.getDisplay(), encode(order))));
        }

        private ServiceRequest request(CodeableConcept code) {
            return new ServiceRequest()
                    .setStatus(ServiceRequest.ServiceRequestStatus.DRAFT)
                    .setIntent(ServiceRequest.ServiceRequestIntent.PROPOSAL)
                    .setCode(code)
                    .setSubject(new Reference("Patient/" + patientId));
        }

        private static String encode(ServiceRequest request) {
            return FHIR.newJsonParser().encodeResourceToString(request);
        }
    }
}
