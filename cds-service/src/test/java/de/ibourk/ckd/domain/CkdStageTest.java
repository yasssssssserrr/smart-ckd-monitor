package de.ibourk.ckd.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CkdStageTest {

    /** The same cases the app's TypeScript tests use. */
    static List<Arguments> kdigoCases() {
        JsonNode fixture = JsonMapper.builder().build().readTree(Path.of("../shared/kdigo-stages.json").toFile());
        List<Arguments> cases = new ArrayList<>();
        for (JsonNode c : fixture.get("cases")) {
            cases.add(Arguments.of(c.get("egfr").asDouble(), c.get("stage").asString()));
        }
        return cases;
    }

    @ParameterizedTest(name = "eGFR {0} is {1}")
    @MethodSource("kdigoCases")
    void stagesLikeKdigo(double egfr, String stage) {
        assertThat(CkdStage.of(egfr).label()).isEqualTo(stage);
    }

    @Test
    void rejectsNegativeEgfr() {
        assertThatIllegalArgumentException().isThrownBy(() -> CkdStage.of(-1));
    }
}
