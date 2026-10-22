# Phase 2 – Delivery Metrics

## Overview

In Phase 1, we used GitLab merge requests as proxy events for the four DORA metrics because the application was not deployed. In Phase 2, changes merged into `main` can be deployed to a running production environment.

GitLab records deployments to the production environment, including their status, commit and timestamps. This allows us to measure delivery performance closer to the real DORA metrics.

## DORA Metrics

### Phase 1 Metrics

| Metric                  | Proxy event in phase 1                  | Where the data comes from                                        | How the proxy differs from the real metric                                                                                                                                                                                                                                                                                                |
|-------------------------|-----------------------------------------|------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Deployment frequency    | Merge request merged into main          | GitLab MR API/list, filtered by target_branch=main, state=merged | Real metric counts actual deploys to production. there's no deploy stage yet, so a merge doesn't mean anything went live. Overstates frequency if merged code never actually ships, and will understate it once real deploys can happen more than once per merge (redeploys, rollback-and-retry).                                         |
| Lead time for changes   | Time from MR created_at to MR merged_at | GitLab MR API (created_at/merged_at fields)                      | Real DORA lead time runs from commit to that code running in production, including deploy time. This proxy drops the "waiting to be deployed" segment entirely, understating true lead time once deploys exist. It also starts the clock at MR creation, not first commit, so time spent on a branch before opening the MR isn't counted. |
| Change failure rate     | Not measurable in phase 1               | -                                                                | Nothing is deployed yet, so there's no production failure to measure. A pipeline failing on a feature branch isn't a change failure - that's a quality gate (checkstyle/tests) catching the issue before merge, the opposite of what this metric tracks.                                                                                  |
| Time to restore service | Not measurable in phase 1               | -                                                                | Requires a live, monitored service that can actually go down. Nothing runs in production yet, so there's no "restore" to time.                                                                                                                                                                                                            | 

### Phase 2 Metrics

| Metric                  | Phase 2 Definition                                                                | Signal and Source                                                                | Query or Calculation                                                                                             | How it still differs from the real metric                                                                                                                                                    |
|-------------------------|-----------------------------------------------------------------------------------|----------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Deployment frequency    | Successful production deployments per day.                                        | GitLab Deployments API, production environment.                                  | Count successful deployments during the selected period / number of days.                                        | A successful GitLab deployment can occur without a new application version being deployed, which overestimates deployment frequency.                                                         |
| Lead time for changes   | Time from commit creation to successful production deployment.                    | Git commit timestamps and GitLab deployment completion timestamps.               | Deployment completion time − commit creation time, calculated for each deployed commit. Report the average.      | The calculation requires mapping every included commit to its first production deployment. Using only the latest commit would underestimate the lead time of older changes.                  |
| Change failure rate     | Percentage of production deployments that cause a failure requiring intervention. | GitLab deployment history and production incident records (not yet implemented). | Number of production deployments causing a failure requiring intervention / total production deployments × 100%. | GitLab reports whether deployment jobs succeed, not whether the application later fails. Without incident records linked to deployments, failures may be missed and the rate underestimated. |
| Time to restore service | Time from detecting a deployment-related failure to restoring service.            | Monitoring alerts and incident records (not yet implemented).                    | Restoration timestamp − detection timestamp.                                                                     | Starting at detection excludes the time before the failure was noticed, underestimating total disruption. Without incident timestamps, this cannot yet be measured reliably.                 |

Phase 1 and 2 metrics are separated for better readability.

## Current Monitoring Setup

Grafana Alloy scrapes application metrics from `localhost:9464/metrics` every 60 seconds and forwards them to the course's VictoriaMetrics instance.

The monitoring system is accessible through Grafana at:

https://monitoring.kubernetes.devops.cs.ut.ee

The deployment pipeline uses GitLab's production environment and executes `deploy-app.sh`, which builds and starts the application using Docker Compose.

## Dashboard Implementation

Two dashboard panels will be implemented:

1. Deployment frequency – successful production deployments over time.
2. Lead time for changes – elapsed time between commit creation and successful deployment.

The required deployment signals are available in GitLab. Their export to VictoriaMetrics and the Grafana queries still need to be implemented and verified.
