# Decisions

Design decisions for the Clojure and Rama plugins that a stage prompt or a
reader of the code needs to know and that the code cannot say for itself.
One entry per decision, newest last. Stage prompts cite entries by id.

## D-001 — nREPL evaluation runs under the Scripting page's permission set

**Decided by** Durant, 2026-11-30. **Applies to** stage 11 (`TODO_clojure.md`
Part C1).

**Decision.** A form evaluated over the Clojure plugin's nREPL server runs
with exactly the permission set a `.clj` script run from the Scripts menu
would get at that moment: the four `execute_scripts_without_*_restriction`
switches on Tools > Preferences > Plugins > Scripting (file read, file write,
network, execute other applications), read again before every evaluation so
a change on that page takes effect at the next form without a restart. The
REPL does not get the user's full rights on the strength of being dev-only
and loopback-bound, which was the alternative.

**Why.** The REPL is a second way to run code against the open map next to
the Scripts menu, and both are reached by an agent as well as by Durant. One
permission model for both keeps `FREEPLANE_PERMISSIONS.md` a single list, and
an agent's REPL session cannot do what its scripts cannot. The cost is the
small public surface on `freeplane_plugin_script` described below.

**How Freeplane enforces script permissions today** (facts the design rests
on; the Scripting page settings do nothing without them):

- The launcher installs a `SecurityManager` and `freeplane.policy`. Code
  under the installation directory has `AllPermission`; everything else gets
  the policy's small baseline grant (`freeplane_framework/script/freeplane.policy`).
- `ScriptingPolicy.implies` walks the class loader chain of the class being
  checked. The first `ScriptClassLoader` it meets decides, by the
  `ScriptingSecurityManager` currently set on it
  (`freeplane_plugin_script/.../ScriptingPolicy.java`, the loop at the end of
  `implies`). A class whose chain holds no `ScriptClassLoader` gets the
  baseline grant only.
- `GenericScript.execute` sets that security manager from the Scripting page
  before every run and makes its `ScriptClassLoader` the thread's context
  class loader (`GenericScript.java`, the `doPrivileged` block in `execute`).
  Clojure compiles each form into a class defined by a
  `clojure.lang.DynamicClassLoader` whose parent is the context class loader,
  so the compiled class's chain contains the `ScriptClassLoader` and the
  policy governs it. This is how Clojure scripts are governed today.
- An nREPL session evaluates on its own thread with its own
  `DynamicClassLoader`, parented on the context class loader of the thread
  that created the session. Nothing puts a `ScriptClassLoader` in that chain,
  so REPL-compiled code would get the baseline grant: less than a script with
  file read on, and not adjustable from the Scripting page. "The user's full
  rights" was never on offer without extra work either.

**Design** (stage 11 implements it; details in the stage prompt):

1. The nREPL server is started on a thread whose context class loader is a
   `ScriptClassLoader` whose parent is the Clojure plugin bundle's class
   loader. Every session's `DynamicClassLoader` then descends from it, every
   class the REPL compiles falls under `ScriptingPolicy`, and `clojure.*`,
   `nrepl.*` and `cider.*` stay visible through the parent.
2. Before each `eval` or `load-file`, an nREPL middleware reads the Scripting
   page (`new ScriptingPermissions(ResourceController.getSecuredProperties())`)
   and applies it to that `ScriptClassLoader`.
3. `freeplane_plugin_script` gains two public methods on `ScriptClassLoader`,
   `createClassLoader(ClassLoader parent)` and
   `applyPermissions(ScriptingPermissions)`, because
   `ScriptingPermissions.getScriptingSecurityManager()` and the
   `ScriptingSecurityManager` class are package-private. No other script
   plugin code changes; `GenericScript` keeps its own path.

**Sub-decisions taken with it** (coordinator, 2026-11-30; overturn here if
wrong):

- "Script execution enabled" (`execute_scripts_without_asking`, the Ask
  dialog): checked once when the server starts. *No* means the server does
  not start and the log says why. *Ask* and *Yes* start it; switching the
  REPL preference on is the consent, and its tooltip says so. No dialog per
  form, since a REPL evaluates hundreds of forms a session.
- The signed-script bypass (`signed_script_are_trusted`) does not apply:
  REPL forms are never signed scripts.
- "Permit AI requests" is enforced by the AI plugin on a script context, not
  by the security manager; the REPL has no script context and does not reach
  the AI plugin. Out of scope; the README says so.

**What tests can and cannot prove.** The permission mapping and the class
loader chain are unit-testable. Enforcement itself needs a `SecurityManager`,
which JDK 24 and later refuse to install, and the stage gates run on JDK 25.
So enforcement is proven in the manual acceptance on the app's own JRE, and
the JUnit enforcement test skips with `Assume` where the manager is
unavailable. Note that Freeplane's whole script permission model rides on
the deprecated `SecurityManager`; the REPL inherits that fate, no more.

**Open risk.** The class loader topology inside the OSGi app has only been
reasoned about, never observed (`TODO_clojure.md` A3.1, the manual preflight
`ps-1x06`). If `freeplane.script` or `nrepl.server` fail to load through the
chain above in the running app, stage 11 reports it as a deviation and the
fallback is decided here, not in the stage.

## D-001a — nREPL's own code runs under a permissive script class loader; sessions stay restricted

**Decided by** Durant, 2026-12-02 (charter interview, `docs/stages/forecasts/CHARTER.md`).
**Amends** D-001 design item 1. **Applies to** stage 12.

**Problem** (stage 11 report, Open question 1). nREPL and CIDER are source jars. Their classes are
compiled on the `clojure-nrepl` thread by `DynamicClassLoader`s whose parent is the thread's context
class loader, the one restricted `ScriptClassLoader` of D-001. `ScriptingPolicy.implies` therefore
governs nREPL's own socket code with the Scripting page's set, and `ScriptingSecurityManager` grants no
`SocketPermission` unless "Permit network operations" is on, so with that switch off the server cannot
accept a connection. The alternative, documenting network-on as a precondition, was offered and
declined.

**Decision.** The service creates two `ScriptClassLoader`s, both parented on the plugin bundle loader:

1. the *server loader*, given `ScriptingPermissions.getPermissiveScriptingPermissions()` once (all four
   switches on, which `ScriptingSecurityManager` turns into `AllPermission`). It is the context class
   loader while `freeplane.repl`, `nrepl.*` and `cider.*` are required and the server is started, so
   every class nREPL and CIDER compile descends from it;
2. the *session loader*, restricted, refreshed from the Scripting page before every `eval` and
   `load-file` exactly as D-001 says. The permission middleware makes it the handling thread's context
   class loader for the duration of every message, so a session created by `clone` (and a session
   thread respawned by `interrupt`) gets a fresh `DynamicClassLoader` parented on it: nREPL's
   `dynamic-classloader` reuses the topmost `DynamicClassLoader` above the context loader when there is
   one, and the session loader has none above it.

What a REPL form may do is unchanged from D-001: the frame compiled in the session is on the stack of
every checked call, and its loader chain ends in the restricted loader. What changes is that nREPL's
transport, CIDER's completion and documentation lookups and the accept loop are the plugin's code, with
the plugin's rights, as they would be if they were Java in the bundle jar.

**Not decided here.** Whether some `RuntimePermission` has to be granted to session code for a trivial
form to evaluate at all under the installed `SecurityManager` (class definition, context-loader reads).
Stage 12's in-app acceptance measures that with every switch off; if it fails, the answer is a further
amendment, not a `doPrivileged` added by an executor.

