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

(defn- empty-class-loader []
  (java.net.URLClassLoader. (make-array java.net.URL 0)))

;; The service always binds both vars before the server starts; the tests above
;; exercise the refresh and run with a session class loader bound, as in production.
(use-fixtures :each
  (fn [run-test]
    (binding [middleware/*session-class-loader* (empty-class-loader)]
      (run-test))))

(defn- with-context-class-loader-for-test
  "Calls f with loader as the context class loader, restoring the original."
  [loader f]
  (let [thread (Thread/currentThread)
        original (.getContextClassLoader thread)]
    (try
      (.setContextClassLoader thread loader)
      (f)
      (finally (.setContextClassLoader thread original)))))

(deftest wrap-permissions-makes-the-session-loader-the-context-loader-for-describe-and-clone
  (let [session-loader (empty-class-loader)
        previous (empty-class-loader)
        observed (atom [])
        handler (middleware/wrap-permissions
                 (fn [{:keys [op]}]
                   (swap! observed conj [op (.getContextClassLoader (Thread/currentThread))])
                   :handled))]
    (with-context-class-loader-for-test
      previous
      (fn []
        (binding [middleware/*session-class-loader* session-loader]
          (is (= :handled (handler {:op "describe"})))
          (is (identical? previous (.getContextClassLoader (Thread/currentThread))))
          (is (= :handled (handler {:op "clone"})))
          (is (identical? previous (.getContextClassLoader (Thread/currentThread)))))))
    (is (= ["describe" "clone"] (mapv first @observed)))
    (is (every? #(identical? session-loader (second %)) @observed))))

(deftest wrap-permissions-restores-the-previous-loader-when-the-handler-throws
  (let [session-loader (empty-class-loader)
        previous (empty-class-loader)
        handler (middleware/wrap-permissions
                 (fn [_]
                   (is (identical? session-loader (.getContextClassLoader (Thread/currentThread))))
                   (throw (ex-info "handler failed" {}))))]
    (with-context-class-loader-for-test
      previous
      (fn []
        (binding [middleware/*session-class-loader* session-loader]
          (is (thrown-with-msg? clojure.lang.ExceptionInfo #"handler failed" (handler {:op "clone"})))
          (is (identical? previous (.getContextClassLoader (Thread/currentThread)))))))))

(deftest wrap-permissions-restores-a-null-previous-loader
  (let [session-loader (empty-class-loader)
        handler (middleware/wrap-permissions
                 (fn [_] (.getContextClassLoader (Thread/currentThread))))]
    (with-context-class-loader-for-test
      nil
      (fn []
        (binding [middleware/*session-class-loader* session-loader]
          (is (identical? session-loader (handler {:op "describe"})))
          (is (nil? (.getContextClassLoader (Thread/currentThread)))))))))

(deftest wrap-permissions-without-a-session-loader-refuses-clone-eval-and-load-file-and-passes-describe
  (doseq [op ["clone" "eval" "load-file"]]
    (let [sent (atom [])
          handled (atom 0)
          tr (transport/fn-transport (fn [_]) (fn [response] (swap! sent conj response)))
          handler (middleware/wrap-permissions (fn [_] (swap! handled inc)))]
      (with-out-str
        (binding [*err* *out*
                  middleware/*refresh-permissions* (fn [])
                  middleware/*session-class-loader* nil]
          (handler {:op op :id "1" :transport tr})))
      (is (zero? @handled) op)
      (is (= 1 (count @sent)) op)
      (is (= #{:done :error} (:status (first @sent))) op)
      (is (re-find #"session-class-loader" (:err (first @sent))) op)))
  (binding [middleware/*session-class-loader* nil]
    (let [previous (.getContextClassLoader (Thread/currentThread))]
      (is (= :handled ((middleware/wrap-permissions (fn [_] :handled)) {:op "describe"})))
      (is (identical? previous (.getContextClassLoader (Thread/currentThread)))))))
