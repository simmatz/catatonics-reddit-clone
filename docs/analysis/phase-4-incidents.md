# Phase 4 incident log

Log of every disruption noticed in production (`ns-catatonics-prod`) from week 14 on.

Rules: write an entry as soon as a disruption is noticed (Kubernetes events disappear after about an hour), and add the
details later. Times are local time (Europe/Tallinn). Do not delete entries, add a correction below them.

## Timeline

| #   | Time (start - end)        | Affected component             | What happened                                                                                                                                                                                                                      | User impact                                                                                              | SLO impact                                         |
|-----|---------------------------|--------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------|----------------------------------------------------|
| 1   | about 11:10 - 11:27       | reddit-api                     | Ready replicas of `reddit-api` dropped to 0, error rate peaked at about 58 %, average response time about 18 s, p95 10 s. Cause not known yet                                                                                      | Yes: requests failed and were very slow for about 15 minutes                                             | Large: the only window with 5xx in the screenshots |
| 2   | about 13:03, 13:46, 15:16 | reddit-api                     | Three more API Pod replacements, seen only as CPU spike (0.27 to 0.39 cores), memory dip and traffic bump on the dashboard. At about 13:02 the Pod `...-mnrmr` also had a container restart (Pod Restarts panel)                   | None visible (error rate 0 %, p95 flat)                                                                  | None visible                                       |
| 3   | 15:30                     | rabbitmq (1 replica)           | Pod `rabbitmq-75d6455697-d2knl` killed by Chaos Mesh, ReplicaSet created `-69m4j` at once, container started within a second                                                                                                       | No HTTP impact visible; live updates not measurable on the dashboard                                     | None visible                                       |
| 4   | 15:45                     | cluster-postgresql-2 (primary) | Primary killed, CloudNativePG failed over to `cluster-postgresql-1`; readiness probe of one `reddit-api` Pod timed out, one Keycloak Pod returned 503; PostgreSQL ready replicas 2 -> 1 -> 2                                       | None visible (error rate 0 %, p95 flat, average response time only a barely visible bump at about 15:48) | None visible                                       |
| 5   | 16:00                     | reddit-api (1 of 2 replicas)   | Pod `...-mnrmr` killed, `PreStopHook failed`, new Pod `...-jhpvg` started (startup probe refused connections while the JVM booted); CPU spike about 0.28 cores                                                                     | None visible (error rate 0 %, p95 flat)                                                                  | None visible                                       |
| 6   | 16:15                     | reddit-api (1 of 2 replicas)   | Pod `...-lsf8v` killed, `PreStopHook failed`, new Pod `...-cj5s4` started, `Running 1/1` about 110 s after creation; ready replicas of `reddit-api` dipped to 1 and came back to 2; CPU spike about 0.25 cores (62 % of the limit) | None visible (error rate 0 %, p95 flat)                                                                  | None visible                                       |

## Notes: how to find out what happened

Run these soon after noticing, events only live about an hour.

```powershell
# What was killed and when (Chaos Mesh kills show up as "Killing")
kubectl -n ns-catatonics-prod get events --sort-by=.lastTimestamp

# Pods: young AGE or RESTARTS > 0 shows the Pod that was replaced
kubectl -n ns-catatonics-prod get pods -o wide

# Which database instance is the primary (check before and after a kill)
kubectl -n ns-catatonics-prod get pods -L role,cnpg.io/instanceRole

# Why a container restarted (OOMKilled, error, ...)
kubectl -n ns-catatonics-prod describe pod <pod>
kubectl -n ns-catatonics-prod logs <pod> --previous
```
