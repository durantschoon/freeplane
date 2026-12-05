/*
 *  Freeplane - mind map editor
 *  Copyright (C) 2024 Freeplane Contributors
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 2 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.freeplane.plugin.clojure;

import java.io.File;
import java.net.URL;
import java.util.Hashtable;
import java.util.Objects;
import java.util.Properties;

import org.freeplane.core.resources.ResourceController;
import org.freeplane.core.util.LogUtils;
import org.freeplane.features.mode.ModeController;
import org.freeplane.features.mode.mindmapmode.MModeController;
import org.freeplane.main.application.CommandLineOptions;
import org.freeplane.main.osgi.IModeControllerExtensionProvider;
import org.freeplane.plugin.script.ScriptingPermissions;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

public class Activator implements BundleActivator {

    private static final String PREFERENCES_RESOURCE = "preferences.xml";
    private static final String DEFAULTS_RESOURCE = "defaults.properties";
    private ClojureNreplService nreplService;

    @Override
    public void start(final BundleContext context) throws Exception {
        final Hashtable<String, String[]> properties = new Hashtable<String, String[]>();
        properties.put("mode", new String[] { MModeController.MODENAME });
        context.registerService(IModeControllerExtensionProvider.class.getName(),
            new IModeControllerExtensionProvider() {
                @Override
                public void installExtension(final ModeController modeController, CommandLineOptions options) {
                    addPluginDefaults();
                    addPreferencesToOptionPanel((MModeController) modeController);
                    startNreplServerIfEnabled();
                }
            }, properties);
    }

    private void addPluginDefaults() {
        final URL defaults = getClass().getResource(DEFAULTS_RESOURCE);
        Objects.requireNonNull(defaults, "cannot open defaults");
        Properties properties = new Properties();
        ResourceController.loadProperties(properties, defaults);
        ResourceController.getResourceController().addDefaults(properties);
    }

    private void addPreferencesToOptionPanel(MModeController modeController) {
        final URL preferences = getClass().getResource(PREFERENCES_RESOURCE);
        Objects.requireNonNull(preferences, "cannot open preferences");
        modeController.getOptionPanelBuilder().load(preferences);
    }

    private void startNreplServerIfEnabled() {
        try {
            ResourceController resourceController = ResourceController.getResourceController();
            NreplSettings.Result parsed = NreplSettings.parse(
                resourceController.getProperty(NreplSettings.ENABLED_PROPERTY),
                resourceController.getProperty(NreplSettings.PORT_PROPERTY),
                resourceController.getProperty(NreplSettings.CIDER_MIDDLEWARE_PROPERTY));
            if (!parsed.isValid()) {
                LogUtils.warn("Clojure nREPL server not started: " + parsed.problem());
                return;
            }
            if (!parsed.settings().enabled()) {
                return;
            }
            nreplService = new ClojureNreplService(parsed.settings(),
                new File(resourceController.getFreeplaneUserDirectory()),
                clojureRuntimeLoader(resourceController), permissionSource(resourceController));
            nreplService.start();
        } catch (Throwable failure) {
            LogUtils.severe("Clojure nREPL server not started: " + failure, failure);
        }
    }

    private ClassLoader clojureRuntimeLoader(ResourceController resourceController) {
        File pluginLibDirectory = new File(new File(new File(resourceController.getInstallationBaseDir(), "plugins"),
            Activator.class.getPackage().getName()), "lib");
        return new JarTimestampResourceLoader(pluginLibDirectory, ClojureNreplService.class.getClassLoader());
    }

    private PermissionSource permissionSource(final ResourceController resourceController) {
        return new PermissionSource() {
            @Override
            public ScriptingPermissions current() {
                return new ScriptingPermissions(resourceController.getSecuredProperties());
            }

            @Override
            public String scriptExecutionSetting() {
                return resourceController.getProperty(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_ASKING);
            }
        };
    }

    @Override
    public void stop(final BundleContext context) throws Exception {
        if (nreplService != null) {
            nreplService.stop();
            nreplService = null;
        }
    }
}
