(ns freeplane.repl-test
  (:require [clojure.test :refer :all]
            [freeplane.repl :as repl])
  (:import (javax.swing SwingUtilities)))

;; transaction!, controller, current-node and selected-nodes need the running
;; application (a mode controller and a map), so they are not unit-tested here.

(deftest on-edt-runs-the-function-on-the-event-dispatch-thread
  (is (not (SwingUtilities/isEventDispatchThread)))
  (let [observed (atom nil)
        value (repl/on-edt (fn []
                             (reset! observed (SwingUtilities/isEventDispatchThread))
                             :result))]
    (is (true? @observed))
    (is (= :result value))))

(deftest on-edt-calls-directly-when-already-on-the-edt
  (is (= [true :nested]
         (repl/on-edt (fn []
                        [(SwingUtilities/isEventDispatchThread)
                         (repl/on-edt (fn [] :nested))])))))

(deftest on-edt-rethrows-the-original-exception
  (let [thrown (try (repl/on-edt (fn [] (throw (IllegalStateException. "boom"))))
                    nil
                    (catch Throwable t t))]
    (is (instance? IllegalStateException thrown))
    (is (= "boom" (.getMessage ^Throwable thrown)))))

(deftest repl-namespace-source-mentions-no-nrepl
  ;; freeplane.repl is required for every script run; it must not depend on nREPL.
  ;; Checked on the source text because nREPL may already be loaded in this JVM.
  (let [source (slurp (clojure.java.io/resource "freeplane/repl.clj"))]
    (is (not (re-find #"nrepl\." source)))))
