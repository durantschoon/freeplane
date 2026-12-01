(ns freeplane.repl
  "Helpers for a live nREPL session attached to the running Freeplane (aliased
  repl in the user namespace), and the middleware that applies the Scripting
  preferences' permission set before every evaluation.

  This namespace is accrete-only: functions may be added, never removed or
  changed incompatibly. A true break gets a new namespace."
  (:require [nrepl.middleware :as middleware]
            [nrepl.middleware.interruptible-eval]
            [nrepl.middleware.load-file])
  (:import (java.lang.reflect InvocationTargetException)
           (javax.swing SwingUtilities)
           (org.freeplane.api ControllerRO)
           (org.freeplane.features.mode Controller)
           (org.freeplane.features.mode.mindmapmode MModeController)
           (org.freeplane.plugin.script.proxy ScriptUtils)))

(set! *warn-on-reflection* true)

(defn controller
  "Returns the scripting Controller proxy, the same object as c in a Groovy script."
  []
  (ScriptUtils/c))

(defn current-node
  "Returns the selected node as a scripting Node proxy, the same object as node
  in a Groovy script."
  []
  (ScriptUtils/node))

(defn selected-nodes
  "Returns the selected nodes as a vector of scripting Node proxies."
  []
  (vec (.getSelecteds ^ControllerRO (controller))))

(defn on-edt
  "Calls f with no arguments on the Swing event dispatch thread and returns its
  value. Calls f directly when already on that thread. An exception thrown by f
  is rethrown as itself, never wrapped."
  [f]
  (if (SwingUtilities/isEventDispatchThread)
    (f)
    (let [result (volatile! nil)]
      (try
        (SwingUtilities/invokeAndWait #(vreset! result (f)))
        (catch InvocationTargetException wrapper
          (throw (.getCause wrapper))))
      @result)))

(defn transaction!
  "Runs f with no arguments on the event dispatch thread inside one undo step
  and returns its value. Commits when f returns; rolls back and rethrows when f
  throws."
  [f]
  (on-edt
   (fn []
     (let [mode-controller ^MModeController (Controller/getCurrentModeController)]
       (.startTransaction mode-controller)
       (try
         (let [value (f)]
           (.commit mode-controller)
           value)
         (catch Throwable failure
           (.rollback mode-controller)
           (throw failure)))))))

(def ^:dynamic *refresh-permissions*
  "Function of no arguments that applies the Scripting preferences' permission
  set to the class loader REPL forms are compiled under. The Clojure plugin's
  nREPL service stores it here before the server starts."
  nil)

(defn wrap-permissions
  "nREPL middleware: before every eval and load-file message, refreshes the
  permission set from the Scripting preferences, then passes the message on
  unchanged."
  [handler]
  (fn [{:keys [op] :as message}]
    (when (contains? #{"eval" "load-file"} op)
      (when-let [refresh *refresh-permissions*]
        (refresh)))
    (handler message)))

(middleware/set-descriptor!
 #'wrap-permissions
 {:requires #{}
  :expects #{#'nrepl.middleware.interruptible-eval/interruptible-eval
             #'nrepl.middleware.load-file/wrap-load-file}
  :handles {}})
