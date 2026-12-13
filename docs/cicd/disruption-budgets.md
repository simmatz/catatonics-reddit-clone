# Pod Spreading and Disruption Budgets

## Overview

To improve availability during node failures and planned maintenance, replicated services are distributed across Kubernetes nodes and protected by PodDisruptionBudgets (PDBs).

The configuration is maintained in the Helm repository and shared between staging and production.

## Pod Spreading

The backend, frontend and Keycloak each have two replicas. PostgreSQL also has two instances managed by CloudNativePG.

The backend and frontend already use topology spread constraints. The same configuration has been added to Keycloak in the `feature/pod-spreading-pdb` branch and is awaiting review and deployment.

```yaml
topologySpreadConstraints:
  - maxSkew: 1
    topologyKey: kubernetes.io/hostname
    whenUnsatisfiable: ScheduleAnyway
    labelSelector:
      matchLabels:
        app: reddit-keycloak
```

The same configuration is used for the backend and frontend with their respective application labels.

`ScheduleAnyway` was selected instead of `DoNotSchedule` to prefer balanced replica placement without introducing a hard scheduling restriction during rolling updates, autoscaling or reduced node availability.

The trade-off is that replica separation is preferred rather than guaranteed.

PostgreSQL uses the preferred pod anti-affinity configuration managed by CloudNativePG.

## PodDisruptionBudgets

The Helm chart defines PDBs for the backend, frontend and Keycloak in `reddit/templates/pod-disruption-budgets.yaml`.

Each application PDB uses:

```yaml
maxUnavailable: 1
```

With two healthy replicas, this permits one voluntary disruption at a time per component while retaining at least one available replica.

PostgreSQL has an operator-managed PDB protecting the primary instance.

| Component | Replicas | Disruption policy |
|---|---:|---|
| Backend | 2 | maxUnavailable: 1 |
| Frontend | 2 | maxUnavailable: 1 |
| Keycloak | 2 | maxUnavailable: 1 |
| PostgreSQL | 2 | Operator-managed primary protection |
| RabbitMQ | 1 | No PDB |
| Silo | 1 | No PDB |

RabbitMQ and Silo remain single-replica components. A PDB requiring their only replica to remain available could block voluntary eviction without providing redundancy.

## Validation

### Replica placement

Replica placement was inspected on 13 December 2026 using:

```bash
kubectl get pods -n ns-catatonics-staging -o wide
kubectl get pods -n ns-catatonics-prod -o wide
```

The following node distribution was observed before deploying the Keycloak topology spread change:

| Component | Staging nodes | Production nodes |
|---|---|---|
| Backend | do-worker12, do-worker4 | do-worker4, do-master3 |
| Frontend | do-worker2, do-master2 | do-worker8, do-worker7 |
| Keycloak | do-worker1, do-worker12 | do-worker12, do-worker1 |
| PostgreSQL | do-worker4, do-worker10 | do-worker11, do-worker4 |

All ten pods in each namespace were Running and Ready, with zero restarts reported for the current pods.

All replicated components had their replicas placed on distinct nodes in both environments.

### Disruption budget status

The active PDBs were inspected using:

```bash
kubectl get pdb -n ns-catatonics-staging
kubectl get pdb -n ns-catatonics-prod
```

Both environments reported identical results:

| PDB | Min available | Max unavailable | Allowed disruptions |
|---|---:|---:|---:|
| reddit-api | N/A | 1 | 1 |
| reddit-app | N/A | 1 | 1 |
| reddit-keycloak | N/A | 1 | 1 |
| cluster-postgresql-primary | 1 | N/A | 0 |

The application PDBs permit one voluntary disruption per replicated component in the observed healthy state.

The PostgreSQL primary PDB prevents direct voluntary eviction of the primary. Planned maintenance affecting its node may require an operator-coordinated switchover.

### Helm validation

The updated Helm chart was validated locally for both environments:

```bash
helm lint reddit -f reddit/values-staging.yaml --set api.image.tag=test --set app.image.tag=test

helm lint reddit -f reddit/values-prod.yaml --set api.image.tag=test --set app.image.tag=test
```

Both checks passed with zero failed charts.

Rendered manifests were also inspected using `helm template`. Both environments contained three topology spread constraints and three application PDBs with the expected selectors and values.

### Post-deployment validation

Pending merge and deployment of the Keycloak topology spread change.

The updated configuration, rollout status, replica readiness, node placement and PDB status will be verified in staging and production after deployment.

## Expected Behaviour During Disruptions

Based on the observed replica placement, losing a single node should not remove both replicas of the same replicated component.

During voluntary disruptions, the application PDBs restrict eviction when the remaining availability would fall below the configured budget.

PDBs do not prevent involuntary disruptions such as unexpected node failures. They also do not directly control Deployment rolling updates, which are governed by the Deployment update strategy.

PostgreSQL can promote its standby instance if the primary fails, although temporary database unavailability may occur during failover.

RabbitMQ and Silo remain single points of failure. Their disruption may temporarily affect real-time messaging and image storage respectively.

## Limitations

- Soft topology spread constraints do not guarantee replica separation.
- Cluster-wide node listing is restricted by RBAC. Replica distribution was verified using pod placement information in both namespaces.
- No manual node drain was performed on the shared course cluster.
- The observed replica placement and PDB status are verified results. Behaviour during future node failures and maintenance is predicted rather than demonstrated by this validation.
- The new Keycloak configuration has passed local validation but has not yet been deployed.