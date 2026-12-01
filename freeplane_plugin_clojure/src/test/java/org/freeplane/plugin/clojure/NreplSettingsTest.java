package org.freeplane.plugin.clojure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.Test;

public class NreplSettingsTest {

    @Test
    public void usesDefaultsWhenAllThreeValuesAreMissing() {
        NreplSettings.Result result = NreplSettings.parse(null, null, null);

        assertThat(result.isValid()).isTrue();
        assertThat(result.settings().enabled()).isFalse();
        assertThat(result.settings().port()).isEqualTo(7888);
        assertThat(result.settings().ciderMiddleware()).isFalse();
    }

    @Test
    public void parsesValidValues() {
        NreplSettings.Result result = NreplSettings.parse("true", "7000", "true");

        assertThat(result.isValid()).isTrue();
        assertThat(result.settings().enabled()).isTrue();
        assertThat(result.settings().port()).isEqualTo(7000);
        assertThat(result.settings().ciderMiddleware()).isTrue();
    }

    @Test
    public void rejectsPortThatIsNotAnInteger() {
        NreplSettings.Result result = NreplSettings.parse("true", "seven", "false");

        assertThat(result.isValid()).isFalse();
        assertThat(result.problem()).contains("clojure_nrepl_port").contains("seven");
    }

    @Test
    public void rejectsNegativePort() {
        NreplSettings.Result result = NreplSettings.parse("true", "-1", "false");

        assertThat(result.isValid()).isFalse();
        assertThat(result.problem()).contains("clojure_nrepl_port").contains("-1");
    }

    @Test
    public void rejectsPortAboveTheRange() {
        NreplSettings.Result result = NreplSettings.parse("true", "65536", "false");

        assertThat(result.isValid()).isFalse();
        assertThat(result.problem()).contains("clojure_nrepl_port").contains("65536");
    }

    @Test
    public void acceptsPortZeroAsEphemeral() {
        NreplSettings.Result result = NreplSettings.parse("true", "0", "false");

        assertThat(result.isValid()).isTrue();
        assertThat(result.settings().port()).isEqualTo(0);
    }

    @Test
    public void acceptsPortAtTheUpperBound() {
        assertThat(NreplSettings.parse("true", "65535", "false").isValid()).isTrue();
    }
}
