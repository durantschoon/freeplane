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

(deftest wrap-permissions-refreshes-only-for-eval-and-load-file
  (let [refreshed (atom 0)
        passed (atom [])
        handler (repl/wrap-permissions (fn [message] (swap! passed conj message) :handled))]
    (binding [repl/*refresh-permissions* #(swap! refreshed inc)]
      (is (= :handled (handler {:op "eval" :code "1"})))
      (handler {:op "load-file"})
      (handler {:op "describe"}))
    (is (= 2 @refreshed))
    (is (= [{:op "eval" :code "1"} {:op "load-file"} {:op "describe"}] @passed))))

(deftest wrap-permissions-works-without-a-refresh-function
  (is (= :handled ((repl/wrap-permissions (fn [_] :handled)) {:op "eval"}))))
