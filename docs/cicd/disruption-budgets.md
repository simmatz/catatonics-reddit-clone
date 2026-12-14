# Pod Spreading and Disruption Budgets

## Overview

To improve availability during node failures and planned maintenance, replicated services are distributed across Kubernetes nodes and protected by PodDisruptionBudgets (PDBs).

The configuration is maintained in the Helm repository and shared between staging and production.

## Pod Spreading

The backend, frontend and Keycloak each have two replicas. PostgreSQL also has two instances managed by CloudNativePG.

The backend, frontend and Keycloak use topology spread constraints. The Keycloak configuration was introduced in the `feature/pod-spreading-pdb` branch, merged into the main branch and successfully deployed to both staging and production.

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

Both staging and production use two PostgreSQL instances. Therefore, the requirement to disable the CloudNativePG PDB for a single-instance staging cluster does not apply.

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

The Keycloak topology spread configuration was successfully deployed to staging and production and verified on 14 December 2026.

The active configuration was inspected using:

```bash
kubectl get deployment reddit-keycloak -n ns-catatonics-staging -o jsonpath='{.spec.template.spec.topologySpreadConstraints}'
kubectl get deployment reddit-keycloak -n ns-catatonics-prod -o jsonpath='{.spec.template.spec.topologySpreadConstraints}'
```

Both environments confirmed the expected topology spread configuration:

- maxSkew: 1
- topologyKey: kubernetes.io/hostname
- whenUnsatisfiable: ScheduleAnyway
- labelSelector: app=reddit-keycloak

The following replica placement was observed on 14 December 2026:

| Component | Staging nodes | Production nodes |
|---|---|---|
| Backend | do-worker9, do-worker12 | do-master3, do-worker4 |
| Frontend | do-worker7, do-worker11 | do-worker12, do-worker11 |
| Keycloak | do-worker12, do-worker3 | do-worker1, do-worker3 |
| PostgreSQL | do-worker4, do-worker10 | do-worker10, do-worker11 |

All replicated components were distributed across distinct nodes in both environments.

The production deployment completed successfully through the GitLab CI/CD pipeline. After deployment, all ten production pods were Running and Ready, and the PostgreSQL cluster reported two healthy instances.

The backend and Keycloak experienced temporary startup failures caused by refused PostgreSQL connections. Both components recovered successfully.

The production rollout also encountered a temporary namespace memory quota restriction when creating an additional Keycloak replica. The rollout continued successfully once sufficient quota became available.

The PDB status remained unchanged in both environments. Each application PDB allowed one voluntary disruption, while the PostgreSQL primary PDB allowed zero.

After the production rollout, Chaos Mesh terminated one frontend pod. Kubernetes created a replacement pod, which reached the Ready state. The user-facing impact of this individual disruption was not measured.

The topology spread configuration and PDB status are verified in both environments.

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
- Namespace resource quotas can temporarily restrict the creation of additional replicas during rolling updates and autoscaling.
- Replica placement represents a point-in-time observation and may change after subsequent scheduling decisions.
- The user-facing impact of the observed Chaos Mesh frontend disruption was not measured separately.