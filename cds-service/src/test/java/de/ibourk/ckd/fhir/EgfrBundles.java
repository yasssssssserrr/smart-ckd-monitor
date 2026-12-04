package de.ibourk.ckd.fhir;

import ca.uhn.fhir.context.FhirContext;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Resource;

/** Synthetic eGFR test data. */
public final class EgfrBundles {

    private EgfrBundles() {
    }

    /** A final CKD-EPI 2021 eGFR result. */
    public static Observation egfr(double value, String date) {
        Observation observation = new Observation();
        observation.setStatus(Observation.ObservationStatus.FINAL);
        observation.getCode().addCoding().setSystem("http://loinc.org").setCode("98979-8");
        observation.setValue(new Quantity()
                .setValue(value)
                .setUnit("mL/min/1.73m2")
                .setSystem("http://unitsofmeasure.org")
                .setCode("mL/min/{1.73_m2}"));
        observation.setEffective(new DateTimeType(date));
        return observation;
    }

    /** A search result Bundle as FHIR JSON, as the EHR sends it in the prefetch. */
    public static String bundle(Resource... resources) {
        Bundle bundle = new Bundle().setType(Bundle.BundleType.SEARCHSET);
        for (Resource resource : resources) {
            bundle.addEntry().setResource(resource);
        }
        return FhirContext.forR4Cached().newJsonParser().encodeResourceToString(bundle);
    }
}
