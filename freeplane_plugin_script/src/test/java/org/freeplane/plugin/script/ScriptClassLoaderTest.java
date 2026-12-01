package org.freeplane.plugin.script;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.FilePermission;
import java.security.AllPermission;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.BeforeClass;
import org.junit.Test;

public class ScriptClassLoaderTest {

    @BeforeClass
    public static void scriptClasspathIsSet() {
        if (ScriptResources.getClasspath() == null) {
            ScriptResources.setClasspath(Collections.<String>emptyList());
        }
    }

    @Test
    public void createClassLoaderUsesTheSuppliedParent() {
        ClassLoader parent = new ClassLoader() {
        };

        assertThat(ScriptClassLoader.createClassLoader(parent).getParent()).isSameAs(parent);
    }

    @Test
    public void createClassLoaderWithoutParentKeepsTheScriptPluginLoader() {
        assertThat(ScriptClassLoader.createClassLoader().getParent())
            .isSameAs(GenericScript.class.getClassLoader());
    }

    @Test
    public void allFlagsOffImplyNoFileRead() {
        ScriptClassLoader loader = ScriptClassLoader.createClassLoader();

        loader.applyPermissions(permissions(false, false, false, false));

        assertThat(loader.implies(new FilePermission("/x", "read"))).isFalse();
    }

    @Test
    public void readFlagImpliesFileRead() {
        ScriptClassLoader loader = ScriptClassLoader.createClassLoader();

        loader.applyPermissions(permissions(true, false, false, false));

        assertThat(loader.implies(new FilePermission("/x", "read"))).isTrue();
        assertThat(loader.implies(new FilePermission("/x", "write"))).isFalse();
    }

    @Test
    public void allFlagsOnImplyAllPermission() {
        ScriptClassLoader loader = ScriptClassLoader.createClassLoader();

        loader.applyPermissions(permissions(true, true, true, true));

        assertThat(loader.implies(new AllPermission())).isTrue();
    }

    private ScriptingPermissions permissions(boolean read, boolean write, boolean network, boolean exec) {
        Map<String, Boolean> flags = new HashMap<String, Boolean>();
        flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_READ_RESTRICTION, read);
        flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_WRITE_RESTRICTION, write);
        flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_NETWORK_RESTRICTION, network);
        flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_EXEC_RESTRICTION, exec);
        return new ScriptingPermissions(flags);
    }
}
