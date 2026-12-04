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

/** Albuminuria categories and the heat map, from the same fixture the app's TypeScript tests use. */
class CkdRiskTest {

    private static JsonNode fixture(String key) {
        return JsonMapper.builder().build().readTree(Path.of("../shared/kdigo-stages.json").toFile()).get(key);
    }

    static List<Arguments> albuminuriaCases() {
        List<Arguments> cases = new ArrayList<>();
        for (JsonNode c : fixture("albuminuria")) {
            cases.add(Arguments.of(c.get("uacr").asDouble(), c.get("stage").asString()));
        }
        return cases;
    }

    static List<Arguments> heatMapCells() {
        List<Arguments> cells = new ArrayList<>();
        for (JsonNode c : fixture("heatMap")) {
            cells.add(Arguments.of(c.get("g").asString(), c.get("a").asString(), c.get("risk").asString()));
        }
        return cells;
    }

    @ParameterizedTest(name = "UACR {0} mg/g is {1}")
    @MethodSource("albuminuriaCases")
    void categorisesAlbuminuriaLikeKdigo(double uacr, String stage) {
        assertThat(AlbuminuriaStage.of(uacr).label()).isEqualTo(stage);
    }

    @ParameterizedTest(name = "{0} {1} is {2} risk")
    @MethodSource("heatMapCells")
    void readsTheHeatMapLikeKdigo(String gfr, String albuminuria, String risk) {
        CkdStage stage = List.of(CkdStage.values()).stream().filter(s -> s.label().equals(gfr)).findFirst().orElseThrow();

        assertThat(CkdRisk.of(stage, AlbuminuriaStage.valueOf(albuminuria)).label()).isEqualTo(risk);
    }

    @Test
    void fixtureCoversEveryCell() {
        assertThat(heatMapCells()).hasSize(CkdStage.values().length * AlbuminuriaStage.values().length);
    }

    @Test
    void rejectsNegativeUacr() {
        assertThatIllegalArgumentException().isThrownBy(() -> AlbuminuriaStage.of(-1));
    }
}
