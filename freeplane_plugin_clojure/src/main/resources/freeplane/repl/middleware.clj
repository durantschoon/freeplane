(ns freeplane.repl.middleware
  "nREPL middleware that applies the Scripting preferences' permission set
  before every evaluation. Loaded only when the nREPL server starts."
  (:require [nrepl.middleware :as middleware]
            [nrepl.middleware.interruptible-eval]
            [nrepl.middleware.load-file]
            [nrepl.misc :as misc]
            [nrepl.transport :as transport]))

(def ^:dynamic *refresh-permissions*
  "Function of no arguments that applies the Scripting preferences' permission
  set to the class loader REPL forms are compiled under. The Clojure plugin's
  nREPL service stores it here before the server starts."
  nil)

(defn wrap-permissions
  "nREPL middleware: before every eval and load-file message, refreshes the
  permission set from the Scripting preferences, then passes the message on
  unchanged. When no refresh function is set, answers eval and load-file with
  an error and does not call the handler."
  [handler]
  (fn [{:keys [op] :as message}]
    (if (contains? #{"eval" "load-file"} op)
      (if-let [refresh *refresh-permissions*]
        (do (refresh)
            (handler message))
        (do (binding [*out* *err*]
              (println "freeplane.repl.middleware: *refresh-permissions* is not set; refusing" op))
            (transport/send (:transport message)
                            (misc/response-for message
                                               {:status #{:done :error}
                                                :err "freeplane.repl.middleware/*refresh-permissions* is not set: the Scripting permissions cannot be applied, so this evaluation was refused.\n"}))))
      (handler message))))

(middleware/set-descriptor!
 #'wrap-permissions
 {:requires #{}
  :expects #{#'nrepl.middleware.interruptible-eval/interruptible-eval
             #'nrepl.middleware.load-file/wrap-load-file}
  :handles {}})
