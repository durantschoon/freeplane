package org.freeplane.plugin.clojure;

import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.Test;
import org.osgi.framework.BundleContext;

public class ActivatorTest {

    @Test
    public void startRegistersOnlyTheModeControllerExtensionAndStopCompletes() throws Exception {
        BundleContext context = mock(BundleContext.class);
        Activator activator = new Activator();

        activator.start(context);
        activator.stop(context);

        verify(context).registerService(eq("org.freeplane.main.osgi.IModeControllerExtensionProvider"), any(Object.class), any());
        verifyNoMoreInteractions(context);
    }
}
