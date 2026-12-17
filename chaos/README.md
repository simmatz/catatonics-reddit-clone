# Run guide: kill-db-primary (week 15)

Only one k6 test at a time. Tell the team first. Use 2 terminals (PowerShell).

## 0. Before (T-5 min)
```powershell
kubectl -n ns-catatonics-prod get pods -L cnpg.io/instanceRole
kubectl -n ns-catatonics-prod get schedule,podchaos        # the 15-min kill schedule is still running!
```
Do not start between :13 and :17 / :28-:32 / :43-:47 / :58-:02, because the schedule kills a random Pod then and spoils the experiment.
Alternative: pause it for the run, and say so in the doc:
```powershell
kubectl annotate schedule chaos-pod-kill-ns-catatonics-prod -n ns-catatonics-prod experiment.chaos-mesh.org/pause=true
# afterwards: kubectl annotate schedule chaos-pod-kill-ns-catatonics-prod -n ns-catatonics-prod experiment.chaos-mesh.org/pause-
```
(If the schedule is managed by the course, ask before pausing. Otherwise only time the run around it.)
Write down: the name of the current primary, the Grafana time range (start of the run).

## 1. Terminal A: load
```powershell
k6 run -e BASE_URL=https://catatonics-prod.kubernetes.devops.cs.ut.ee --summary-export=chaos-summary.json loadtest/chaos.js
```
Wait about 60 s (steady state, note p95 and error rate on the dashboard).

## 2. Terminal B: inject (at about 60 s)
```powershell
Get-Date -Format o                                   # write down the start time
kubectl apply -f chaos/kill-db-primary.yaml
kubectl -n ns-catatonics-prod get pods -L cnpg.io/instanceRole -w
```
Write down: when the new primary shows `primary`, when the old Pod is `1/1` again.

## 3. Abort (any time)
```powershell
kubectl delete -f chaos/kill-db-primary.yaml         # stops the experiment
# or pause: kubectl annotate podchaos kill-db-primary -n ns-catatonics-prod experiment.chaos-mesh.org/pause=true
# stop k6 with Ctrl+C
```
Abort if: server errors > 5 % for more than 30 s (k6 aborts by itself), or no primary after 120 s, or `reddit-api` has 0 ready replicas for more than 60 s.

## 4. After
```powershell
kubectl delete -f chaos/kill-db-primary.yaml --ignore-not-found
kubectl -n ns-catatonics-prod get events --sort-by=.lastTimestamp > chaos-events.txt
kubectl -n ns-catatonics-prod get cluster cluster-postgresql
```
Evidence to save in `docs/performance/evidence/`: `chaos-summary.json` / k6 console output, Grafana screenshots (Service Health, request/error rate, latency, ready replicas, Pod restarts) for the time range, one trace (Grafana Explore -> VictoriaTraces, search a request with an error or a slow DB span around the kill time).
Check data after: posts/votes count same as before (`GET /api/v1/posts?limit=100`).
