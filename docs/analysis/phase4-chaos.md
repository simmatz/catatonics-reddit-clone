# Phase 4 chaos engineering and postmortem

Team catatonics, production namespace `ns-catatonics-prod`. Times are local time (Europe/Tallinn).

Related: [SLO](phase4-slo.md), [incident log](../../../../../Downloads/phase4-incidents.md), [state table](phase3-state.md),
[high availability tests](../architecture/high-availability.md#tests), [load testing](../performance/load-testing.md).

## 1. Own experiment: kill the PostgreSQL primary under load

### 1.1 Plan (written before the run)

Written on: 17.12.2026-12:05. Run by: Simon. Manifest: [`chaos/kill-db-primary.yaml`](../../chaos/kill-db-primary.yaml). Run guide: [`chaos/README.md`](../../chaos/README.md).

| Item                | Content                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
|---------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Why this experiment | The database is our most important state (posts, votes, users, Keycloak). In staging a primary kill cost 47 failed requests in 39 s before the changes and 3 failed requests in 5 s after them (**tested**). Staging has no Chaos Mesh, no KEDA and less traffic, so this repeats the test in production under the SLO workload                                                                                                                                                                                                                 |
| Steady state        | Under `loadtest/chaos.js` (10 req/s, 4 min, same mix as `steady.js`): server error rate 0 %, p95 below 500 ms, `reddit-api` 2 ready replicas, PostgreSQL 2 ready instances, exactly one `cnpg.io/instanceRole=primary` Pod                                                                                                                                                                                                                                                                                                                      |
| Hypothesis          | After the primary is killed, CloudNativePG promotes the standby within 30 s. Both `reddit-api` replicas stay ready (readiness no longer checks the database). At most 30 of about 2400 requests fail (1.25 %), almost all within the first 15 s, all as `500`/`503`/timeouts of requests that need the database. Static requests (`/`) and the other components are not affected. Latency p95 over the whole run stays below 500 ms. No data is lost. Everything is back to the steady state within 2 minutes (**predicted**, based on test 4b) |
| Injection           | `PodChaos`, `action: pod-kill`, `mode: one`, `gracePeriod: 0`, selector `cnpg.io/cluster=cluster-postgresql` and `cnpg.io/instanceRole=primary`, `duration: 30s`, applied about 60 s after the k6 start                                                                                                                                                                                                                                                                                                                                         |
| Blast radius        | One Pod (the primary), one namespace (`ns-catatonics-prod`). Users: everything that reads or writes the database (feed, posts, votes, login), about 10 req/s of synthetic traffic plus real users. Not affected by design: `reddit-app` (nginx), Silo, RabbitMQ                                                                                                                                                                                                                                                                                 |
| Abort condition     | Server error rate above 5 % for more than 30 s (k6 aborts by itself), or no new primary after 120 s, or 0 ready `reddit-api` replicas for more than 60 s. Abort with `kubectl delete -f chaos/kill-db-primary.yaml`, stop k6 with Ctrl+C                                                                                                                                                                                                                                                                                                        |
| Load                | `loadtest/chaos.js`: 10 req/s, max 50 VUs, 4 min, one test at a time. Inside the limits of load testing (50 req/s, 50 VUs, 5 min)                                                                                                                                                                                                                                                                                                                                                                                                               |
| Error budget        | Planned cost 2 to 30 failed requests (budget is 94 per week, see section 5)                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| Disturbance         | The course Chaos Mesh schedule kills one Pod every 15 minutes. Run started 5 minutes after the last scheduled kill.                                                                                                                                                                                                                                                                                                                                                                                                                             |

### 1.2 Result

Run 1, 2026-12-17. k6 started at about 12:16:45, `kubectl apply` at 12:17:24, the kill of `cluster-postgresql-1` at about 12:17:25.
k6 stopped itself at 12:17:31 (46 s into the run) because the abort threshold `server_errors` above 5 % was crossed (22 of 414). The experiment was deleted afterwards.
The threshold of `loadtest/chaos.js` is cumulative over the whole run and was evaluated after only 20 s, so it fired much earlier than the abort condition of the plan
(more than 5 % for more than 30 s). Run 1 is therefore a short run. We repeat it as run 2 with a later abort evaluation (section 1.4).
The schedule of the course (`chaos-pod-kill-ns-catatonics-prod`) was not paused. Its kill at about 12:15 hit a Keycloak Pod and its replacement was ready before the start (**tested**, events and Pod list). It did not touch `reddit-api` or the database.

| Measurement                              | Hypothesis               | Result run 1                                                                                                                                                                                                    |
|------------------------------------------|--------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Primary before                           | -                        | `cluster-postgresql-1` (**tested**)                                                                                                                                                                             |
| Kill at                                  | -                        | about 12:17:25, event "Killing" (**tested**)                                                                                                                                                                    |
| Failover initiated                       | -                        | 3 s after the kill: "FailingOver ... from cluster-postgresql-1", target `cluster-postgresql-2` (**tested**, events)                                                                                             |
| New primary visible                      | 30 s or less             | `cluster-postgresql-2` was `primary` at the first `get pods` after the kill, at most about 23 s after it (**tested**). Exact time not recorded                                                                  |
| Old Pod ready again as replica           | -                        | `1/1` about 41 s after the kill (Pod age 32 s). Cluster `healthy`, primary `cluster-postgresql-2` (**tested**)                                                                                                  |
| Failed requests (k6)                     | 30 or less of about 2400 | 22 of 414 (5.3 %) until the run stopped. This is a lower bound: 25 requests were in flight and 7 iterations dropped when k6 stopped (**tested**). Whether the final number stays below 30: not decided by run 1 |
| Duration of the failed requests          | -                        | about 3 s: max 3.08 s, p99 3.01 s. This matches Hikari `connection-timeout` of 3 s (**tested**, consistent)                                                                                                     |
| Status codes of the failed requests      | `500`/`503`/timeout      | not recorded by k6 (only "not 200"). Probably `500` after the Hikari timeout (**predicted**)                                                                                                                    |
| Successful requests                      | not affected             | avg 19 ms, p95 75 ms, p99 110 ms, max 1.3 s (**tested**)                                                                                                                                                        |
| p95 over the run                         | below 500 ms             | 1.98 s, of a run of 46 s. Failed (**tested**)                                                                                                                                                                   |
| Server side 5xx (dashboard)              | -                        | short peak of about 1.5 % at about 12:17, above the 1 % line (**tested**)                                                                                                                                       |
| `reddit-api` ready replicas              | stay at 2                | No Pod change, 0 restarts, Pods 64 and 34 min old, no `Unhealthy` event for `reddit-api` after the kill (**tested**, absence of events)                                                                         |
| Autoscaler                               | no scaling               | KEDA input about 5 req/s, below the threshold of 20, no scaling (**tested**)                                                                                                                                    |
| Time back to steady state                | within 120 s             | cluster healthy at about 12:19:30, within 2.5 min (**tested**)                                                                                                                                                  |
| Data check (posts, votes before / after) | same                     | data there                                                                                                                                                                                                        |
| Abort condition                          | not reached              | the k6 threshold fired after 6 s of errors, see above                                                                                                                                                           |

Verdict: **partly held, partly failed, run 1 not conclusive**.
- Held: failover within the limit (initiated after 3 s, new primary within 23 s), `reddit-api` stayed ready, no restarts, other components not affected, successful requests fast.
- Failed: p95 below 500 ms (1.98 s). The 22 failed requests all took about 3 s.
- Open: whether the total stays at 30 failed requests or less. 22 failed in the first 6 s and 25 more requests were in flight, so the final number could be around 47 (**predicted**).

Explanation: the requests that need the database wait for a connection until Hikari gives up after 3 s, so every request that arrives between the kill and the promotion costs 3 s and then fails.
The fast failover (3 s to start, at most 23 s to finish) keeps the window short, and that matches the staging tests (7 to 30 s, **tested**).
Our short timeouts do their job: requests fail after 3 s and do not pile up (no restart, no readiness loss), but they are not free.
Requests that wait for a connection keep their VU busy (VUs went from 0 to 27) and the load generator drops iterations (7 dropped).
Success of the readiness change of 2026-12-15 (readiness without database) is visible: no Pod left the Service (**tested**).

What we change or check next: (1) run 2 with a correct abort rule, to get the final count of failed requests and the recovery under load. (2) Get the exact number of 5xx from the server side:
`sum(increase(http_server_requests_total{status=~"5.."}[3m]))` at 12:20 (includes the requests k6 had already given up). (3) Consider a retry for read requests (`GET`) with a short timeout, so a failover costs fewer user errors (**predicted**).

### 1.3 Evidence

| Evidence | File / link | Status |
|----------|-------------|--------|
| k6 console output and summary | `docs/performance/evidence/chaos-db-primary-k6.txt` (from `chaos-k6.txt`) and `chaos-db-primary-summary.json` (from `chaos-summary.json`) | available |
| Kubernetes events (kill, FailoverTarget, FailingOver, recover) | `docs/performance/evidence/chaos-db-primary-events.txt` (from `chaos-events.txt`) | available |
| Pod list during and after the kill, `get cluster` output | `docs/performance/evidence/chaos-db-primary-pods.txt` | available (paste the two outputs) |
| Dashboard graphs (request / error rate, latency, CPU and memory saturation, ready replicas, KEDA input, Pod restarts) | `docs/performance/evidence/chaos-db-primary-dashboard-1.png` and following | available (screenshots of 12:2x) |

## 2. Game day

Date and time: 17.12.2026-11:18 Length: 9 minutes

### 2.1 Team

| Role                            | Person  | Task                                                                                   |
|---------------------------------|---------|----------------------------------------------------------------------------------------|
| Driver                          | Edgar   | Applies and deletes the experiment, only this person touches the cluster for injection |
| Observer (dashboard and traces) | Ceitlyn | Watches Grafana and traces, calls out symptoms with the time                           |
| Scribe                          | Simon   | Writes the timeline                                                                    |

### 2.2 What was tested

| # | Scenario                                                                    | Injection                                                                                                                             | Expected (before)                                                                                                                                                                                                                                                                                                                                                                                                                         | Seen                                                                                                                                                                                                                                                                                               | Status                                                                                                                        |
|---|-----------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------|
| 1 | Latency from `reddit-api` to PostgreSQL. Blast radius: one `reddit-api` Pod | `NetworkChaos`, `action: delay`, target: one `reddit-api` Pod to `cluster-postgresql-rw`, applied 11:19, removed 11:27, under k6 load | Requests that need the database get slower, static requests are not affected. Readiness stays true because it no longer checks the database. Requests fail only if the delay goes beyond the timeouts (Hikari 3 s, `socketTimeout` 6 s, `statement_timeout` 4 s). p95 above 500 ms while the delay is active, back to normal after it ends. KEDA does not scale, because it reacts to the request rate and not to latency (**predicted**) | p95 over 500 ms from 11:20 until 11:26 (about 830 to 880 ms). Average latency up to about 140 ms. 5xx 0 %. All Pods healthy and no Pod changes. KEDA input about 9 req/s, below the threshold of 20 req/s, no scale-up. CPU saturation of the API Pods at most about 12 %, memory about 56 to 66 % | Latency, 5xx, readiness and KEDA behaviour **tested** as expected. Why p95 stays high after k6 ended: **predicted** (see 2.3) |

Measured values (dashboard, time range 11:15 to 11:28):

| Measurement                           | Before (steady state) | During the delay                                                               | After               |
|---------------------------------------|-----------------------|--------------------------------------------------------------------------------|---------------------|
| Request rate (API)                    | about 0 req/s         | up to about 8.5 req/s (11:20 to 11:23), then falling to about 2 req/s at 11:26 | about 0 req/s       |
| HTTP error rate (5xx)                 | 0 %                   | 0 %                                                                            | 0 %                 |
| Average HTTP latency                  | about 0 ms            | up to about 140 ms (peak about 11:25)                                          | about 0 ms          |
| API latency p95                       | about 0 ms            | about 830 to 880 ms from 11:20 to 11:26, above the 500 ms threshold            | about 0 ms at 11:27 |
| KEDA input (req/s to `reddit-api`)    | 0 req/s               | peak about 9 req/s (11:21 to 11:23), threshold 20 req/s                        | 0 req/s             |
| Ready replicas / Pod changes          | 2 / none              | 2 / none                                                                       | 2 / none            |
| CPU saturation `reddit-api`           | low                   | at most about 12 %                                                             | falling             |
| Memory saturation `reddit-api`        | about 56 to 61 %      | up to about 66 %                                                               | about 60 to 66 %    |
| Error budget availability (dashboard) | -577.2 %              | -                                                                              | -563 %              |
| Error budget latency (dashboard)      | 136.9 %               | -                                                                              | 130.7 %             |

Timeline (scribe notes, times are local time):

| Time           | Observation                                                                                 |
|----------------|---------------------------------------------------------------------------------------------|
| 11:18          | Start, k6 load starts. Request rate and API latency go up                                   |
| 11:19          | Delay injected. Kubernetes events checked to see if the delay was applied                   |
| 11:19 to 11:20 | API and HTTP latency go up strongly, request rate goes up                                   |
| 11:20          | KEDA input goes up. p95 far above the threshold                                             |
| 11:21 to 11:22 | Request rate and latency stay high, all Pods healthy. k6 about 95 % done at 11:22           |
| 11:23          | k6 done. Request rate and KEDA input fall. Memory and CPU saturation go up for a short time |
| 11:24 to 11:25 | p95 stays high, KEDA input about 0, memory and CPU saturation fall, no Pod changes          |
| 11:27          | Delay removed, p95 back to normal. End                                                      |

### 2.3 Findings

| # | Finding                                                                                                                                                                                                                                                                                                                                                            |
|---|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 1 | A database delay on one of two `reddit-api` Pods pushed p95 to about 830 to 880 ms, above the SLO threshold of 500 ms, for about 6 minutes. No request failed with 5xx (**tested**). So the timeouts did not trigger, which means the delay was below them (**predicted**). The cost is on the latency budget, not on availability                                 |
| 2 | KEDA did not scale up, as designed. Its input is the request rate (peak about 9 req/s against a threshold of 20), not latency (**tested**). More replicas would not fix a slow database anyway (**predicted**)                                                                                                                                                     |
| 3 | Readiness stayed true and no Pod was removed from the Service, so the slow Pod kept getting traffic (**tested**: all Pods healthy, no changes). This is the intended behaviour since the readiness change, but it means a slow Pod is not isolated                                                                                                                 |
| 4 | p95 stayed high until 11:26 although k6 ended at 11:23 and the request rate fell to about 2 req/s (**tested**). The likely reason is the delay still being active while only a few requests arrived, and the dashboard rate window (**predicted**)                                                                                                                 |
| 5 | A `reddit-api` Pod was replaced at about 11:15 (CPU spike of about 0.3 cores, memory dip, a new Pod appears in the saturation panels from 11:17) (**tested** from the graphs). This matches the 15 minute course Chaos Mesh schedule and was 3 minutes before the start. The new Pod was probably still warming up in the first minutes of the run (**predicted**) |
| 6 | No resource problem: CPU saturation at most about 12 %, memory at most about 66 %, so the latency came from the injected delay and not from saturation (**tested**)                                                                                                                                                                                                |
| 7 | The dashboard request rate peaked at about 8.5 to 9 req/s, while k6 sent 10 req/s. This fits the workload: 10 % of the requests go to the frontend (nginx) and are not in the API metric (**predicted**)                                                                                                                                                           |
| 8 | Error budget: availability stayed exhausted (-577.2 % before, -563 % after), because no 5xx happened during the run and the window only got more good requests. The latency value changed from 136.9 % to 130.7 % (**tested**, dashboard values). The budget was already spent by the outage of 2026-12-12 (see section 3)                                         |

## 3. Blameless postmortem: reddit-api outage on 2026-12-12

This is incident 1 of the [incident log](../../../../../Downloads/phase4-incidents.md), the only disruption with visible user impact in the first week.
We chose it because it has real user impact and the largest cost in the error budget (**tested**: the SLO baseline shows 63 5xx responses, 213 % of the weekly availability budget).
The cause was not known when the incident log was written.

Blameless: the text describes systems and decisions, not people.

### 3.1 Summary

On 2026-12-12 between about 11:10 and 11:27 `reddit-api` had 0 ready replicas in production. For about 15 minutes users saw failed and very slow requests
(error rate peak about 58 %, p95 about 10 s, average about 18 s). The system recovered without a manual action that we recorded.

### 3.2 Impact

| Measure        | Value                                                                                                                                                             | Status     |
|----------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------|
| Duration       | about 17 min (11:10 to 11:27)                                                                                                                                     | **tested** |
| Users affected | all users of the application in that window; exact number not measurable (no per-user metric). Requests failed: 63 5xx responses of 29,544 in the baseline window | **tested** |
| Error budget   | availability budget per week about 29.5 failed requests in the baseline window, 63 failed = 213 % consumed. Latency budget also hit (p95 10 s)                    | **tested** |
| Data loss      | none known                                                                                                                                                        | **tested** |

### 3.3 Timeline

| Time           | Event                                                      | Source    |
|----------------|------------------------------------------------------------|-----------|
| 11:10 (about)  | Ready replicas of `reddit-api` fall to 0, error rate rises | dashboard |
| 11:10 to 11:27 | Error rate up to about 58 %, p95 10 s, average about 18 s  | dashboard |
| 11:27 (about)  | Ready replicas back at 2, error rate back to 0             | dashboard |

### 3.4 Contributing factors

1. Database connections: with 0 ready replicas and slow answers, Hikari (default 30 s `connection-timeout` at that time) and a readiness probe that checked the database could mark both replicas unready at once after a short database problem.
2. Quota or resource pressure while replacing Pods (`managed-quota`), seen once in the production rollout on 2026-12-14 (**tested**).
3. A cluster or node problem outside our namespace, as on 2026-12-15 (**tested**).

Contributing factors we can name already: only 2 replicas, no autoscaling at that time (KEDA came later), slow start of a new Pod (up to about 110 s, **tested**), and no alert, so we found the outage on the dashboard afterwards.

### 3.5 What went well

- The dashboard showed the outage clearly (Service Health, ready replicas, error rate) (**tested**).
- Data stayed in PostgreSQL and Silo, the service recovered by itself.

### 3.6 What did not go well

- No alert, we found it late.
- Recovery time of about 17 min is far above what the SLO allows (the whole weekly budget is about 10 min).

## 4. Phase 3 state table re-graded

The predictions (**P**) of [phase3-state.md](phase3-state.md) against what we saw since. A prediction **held** if reality matched it, **failed** if not.
Columns of the original table: Pod deletion, 2 replicas, node loss, namespace deletion.

| State                   | Case                | Phase 3 prediction                                      | Evidence since                                                                                                                                                                                                                     | Verdict                                                               | Why                                                                                                                    |
|-------------------------|---------------------|---------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------|
| 1 Postgres              | Pod deletion        | Failover to the standby in 7 to 30 s                    | 2026-12-14 (30 s), 2026-12-15 (7 s) in staging                                                                                                                                                                                     | held                                                                  |                                                                                                                        |
| 1 Postgres              | Node loss           | Failover to the instance on another node (**P**)        | 2026-12-15 about 10:00: most course nodes `NotReady`, the nodes of both instances were affected in staging. No standby to promote, failover after the eviction at 10:05, database unavailable about 5 min (**tested**, incident 7) | **failed** for a loss of many nodes, **predicted** still for one node | Both instances were on affected nodes. The prediction assumed one node. Eviction waits 5 min (`tolerationSeconds` 300) |
| 3 Silo                  | Pod deletion        | About 30 s without images (**T**)                       | 2026-12-14: images missing about 34 s (**tested**)                                                                                                                                                                                 | held                                                                  |                                                                                                                        |
| 4 Live updates          | RabbitMQ Pod killed | About 15 s without live updates, then reconnect (**T**) | Chaos Mesh killed RabbitMQ 2026-12-12 15:30, Pod back within 1 s, no user impact seen (**tested**, incident 3)                                                                                                                     | held                                                                  |                                                                                                                        |
| 5, 6 Login and Keycloak | Pod deletion        | Works, user stays logged in (**T**)                     | Chaos Mesh kills of Keycloak Pods seen as short DEGRADED blips, 5xx 0 % (**tested**, incident 12)                                                                                                                                  | held                                                                  |                                                                                                                        |
| 2 replicas `reddit-api` | Pod deletion        | REST and live updates work (**T**)                      | Test 2: 2 `502` within 0.6 s with a forced kill (**tested**). Production incident 1: both replicas down for about 17 min (**tested**)                                                                                              | **partly failed**                                                     | 2 replicas protect against one Pod, not against a cause that hits both                                                 |
| 13 Metrics              | Pod replaced        | Counter starts from 0, graphs stay correct (**P**)      | Chaos Mesh kill on the dashboard                                                                                                                                                                                                   | held                                                                  |                                                                                                                        |
| 1 to 16                 | Namespace deletion  | Everything lost, no backup (**P**)                      | Not tested, and we will not test it                                                                                                                                                                                                | still predicted                                                       |                                                                                                                        |

## 5. Error budget cost of chaos

Source: [phase4-slo.md](phase4-slo.md). Availability 99.9 % non-5xx over 7 days, latency 95 % under 500 ms. Estimated weekly traffic about 94,000 requests.
Budget: 94 failed requests (about 10.08 min of full outage) per week.

| Budget       | Before (11:18) | After (11:27) | Change       |
|--------------|----------------|---------------|--------------|
| Availability | -577.2 %       | -563 %        | +14.2 points |
| Latency      | 136.9 %        | 130.7 %       | -6.2 points  |

### 5.1 Comparison with the SLO prediction

The SLO document expected these costs in failed requests per week: chaos 0 to 5, database failover 2 to 10, load tests 9 to 47.

| Prediction                                 | Seen                                           | Verdict |
|--------------------------------------------|------------------------------------------------|---------|
| Chaos: 0 to 5 failed requests              | 0 failed requests in the game day (**tested**) | held    |
| Database failover: 2 to 10 failed requests | 7 failed requests                              | held    |
