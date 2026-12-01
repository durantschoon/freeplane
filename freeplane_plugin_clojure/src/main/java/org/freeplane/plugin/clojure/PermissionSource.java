package org.freeplane.plugin.clojure;

import org.freeplane.plugin.script.ScriptingPermissions;

interface PermissionSource {
    ScriptingPermissions current();

    String scriptExecutionSetting();
}
