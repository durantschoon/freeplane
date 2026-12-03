(ns freeplane.repl.middleware
  "nREPL middleware that makes the restricted session class loader the context
  class loader for every message and applies the Scripting preferences'
  permission set to it before every evaluation. Loaded only when the nREPL
  server starts."
  (:require [nrepl.middleware :as middleware]
            [nrepl.middleware.interruptible-eval]
            [nrepl.middleware.load-file]
            [nrepl.middleware.session]
            [nrepl.misc :as misc]
            [nrepl.transport :as transport]))

(def ^:dynamic *refresh-permissions*
  "Function of no arguments that applies the Scripting preferences' permission
  set to the class loader REPL forms are compiled under. The Clojure plugin's
  nREPL service stores it here before the server starts."
  nil)

(def ^:dynamic *session-class-loader*
  "The restricted class loader REPL sessions are created under. The Clojure
  plugin's nREPL service stores it here before the server starts; every message
  is handled with it as the thread's context class loader, so a session's
  DynamicClassLoader (made by clone, or by interrupt when it replaces the
  session thread) is parented on it."
  nil)

(def ^:private evaluation-ops #{"eval" "load-file"})

(def ^:private session-loader-ops #{"clone" "eval" "load-file"})

(defn- refuse
  "Answers message with an error and does not pass it on. var-name names the
  unset var; err is the text the client receives."
  [message op var-name err]
  (binding [*out* *err*]
    (println (str "freeplane.repl.middleware: " var-name " is not set; refusing") op))
  (transport/send (:transport message)
                  (misc/response-for message {:status #{:done :error} :err err})))

(defn- call-with-context-class-loader
  "Calls f with loader as the current thread's context class loader and puts
  the previous context class loader (null included) back afterwards, also when
  f throws."
  [^ClassLoader loader f]
  (let [thread (Thread/currentThread)
        previous (.getContextClassLoader thread)]
    (try
      (.setContextClassLoader thread loader)
      (f)
      (finally
        (.setContextClassLoader thread previous)))))

(defn wrap-permissions
  "nREPL middleware. Handles every message with *session-class-loader* as the
  thread's context class loader, and before every eval and load-file message
  refreshes the permission set from the Scripting preferences. Without a
  refresh function, eval and load-file are answered with an error; without a
  session class loader, clone, eval and load-file are. Refused messages are not
  passed on; other ops pass through unchanged when no session class loader is
  set."
  [handler]
  (fn [{:keys [op] :as message}]
    (let [refresh *refresh-permissions*
          session-loader *session-class-loader*]
      (cond
        (and (evaluation-ops op) (nil? refresh))
        (refuse message op "*refresh-permissions*"
                "freeplane.repl.middleware/*refresh-permissions* is not set: the Scripting permissions cannot be applied, so this evaluation was refused.\n")

        (and (session-loader-ops op) (nil? session-loader))
        (refuse message op "*session-class-loader*"
                (str "freeplane.repl.middleware/*session-class-loader* is not set: REPL sessions cannot be confined to the restricted class loader, so this "
                     op " was refused.\n"))

        (nil? session-loader)
        (handler message)

        :else
        (call-with-context-class-loader
         session-loader
         (fn []
           (when (evaluation-ops op)
             (refresh))
           (handler message)))))))

(middleware/set-descriptor!
 #'wrap-permissions
 {:requires #{}
  :expects #{#'nrepl.middleware.interruptible-eval/interruptible-eval
             #'nrepl.middleware.load-file/wrap-load-file
             #'nrepl.middleware.session/session}
  :handles {}})
