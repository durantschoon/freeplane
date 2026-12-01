(ns freeplane.repl.middleware-test
  (:require [clojure.test :refer :all]
            [freeplane.repl.middleware :as middleware]
            [nrepl.transport :as transport]))

(deftest wrap-permissions-refreshes-only-for-eval-and-load-file
  (let [refreshed (atom 0)
        passed (atom [])
        handler (middleware/wrap-permissions (fn [message] (swap! passed conj message) :handled))]
    (binding [middleware/*refresh-permissions* #(swap! refreshed inc)]
      (is (= :handled (handler {:op "eval" :code "1"})))
      (handler {:op "load-file"})
      (handler {:op "describe"}))
    (is (= 2 @refreshed))
    (is (= [{:op "eval" :code "1"} {:op "load-file"} {:op "describe"}] @passed))))

(deftest wrap-permissions-refuses-eval-and-load-file-without-a-refresh-function
  (doseq [op ["eval" "load-file"]]
    (let [sent (atom [])
          handled (atom 0)
          tr (transport/fn-transport (fn [_]) (fn [response] (swap! sent conj response)))
          handler (middleware/wrap-permissions (fn [_] (swap! handled inc)))]
      (with-out-str
        (binding [*err* *out*
                  middleware/*refresh-permissions* nil]
          (handler {:op op :id "1" :transport tr})))
      (is (zero? @handled))
      (is (= 1 (count @sent)))
      (is (= #{:done :error} (:status (first @sent))))
      (is (re-find #"refresh-permissions" (:err (first @sent)))))))

(deftest wrap-permissions-passes-other-ops-without-a-refresh-function
  (is (= :handled ((middleware/wrap-permissions (fn [_] :handled)) {:op "describe"}))))
