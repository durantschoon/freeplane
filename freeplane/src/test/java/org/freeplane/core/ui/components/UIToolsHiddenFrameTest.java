package org.freeplane.core.ui.components;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;

import org.junit.Test;

public class UIToolsHiddenFrameTest {
    private static Properties withHiddenFrame(String value) {
        final Properties properties = new Properties();
        properties.setProperty("org.freeplane.test.hiddenframe", value);
        return properties;
    }

    @Test
    public void propertyName_isTheTestOnlyHiddenFrameProperty() {
        assertThat(UITools.HIDDEN_FRAME_PROPERTY).isEqualTo("org.freeplane.test.hiddenframe");
    }

    @Test
    public void hidesMainFrame_whenPropertyIsTrue() {
        assertThat(UITools.hidesMainFrame(withHiddenFrame("true"))).isTrue();
    }

    @Test
    public void showsMainFrame_whenPropertyIsAbsent() {
        assertThat(UITools.hidesMainFrame(new Properties())).isFalse();
    }

    @Test
    public void showsMainFrame_whenPropertyIsFalse() {
        assertThat(UITools.hidesMainFrame(withHiddenFrame("false"))).isFalse();
    }

    @Test
    public void showsMainFrame_whenPropertyIsNotExactlyTrue() {
        // Same exact match as org.freeplane.nosplash.
        assertThat(UITools.hidesMainFrame(withHiddenFrame("TRUE"))).isFalse();
        assertThat(UITools.hidesMainFrame(withHiddenFrame(""))).isFalse();
        assertThat(UITools.hidesMainFrame(withHiddenFrame("yes"))).isFalse();
    }

    @Test
    public void mainFrameHidden_isReadFromTheSystemProperties() {
        assertThat(UITools.MAIN_FRAME_HIDDEN).isEqualTo(UITools.hidesMainFrame(System.getProperties()));
    }

    @Test
    public void noComponentIsTheHiddenMainFrame_withoutTheProperty() {
        assertThat(UITools.MAIN_FRAME_HIDDEN).isFalse();
        assertThat(UITools.isHiddenMainFrame(null)).isFalse();
    }
}
