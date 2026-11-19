# CI access audit

### Output from `kubectl auth can-i --list --as=system:serviceaccount:<namespace>:<serviceaccount>`

| Resources                                       | Non-Resource URLs                      | Resource Names | Verbs                                         |
|:------------------------------------------------|:---------------------------------------|:---------------|:----------------------------------------------|
| `selfsubjectreviews.authentication.k8s.io`      | `[]`                                   | `[]`           | `[create]`                                    |
| `selfsubjectaccessreviews.authorization.k8s.io` | `[]`                                   | `[]`           | `[create]`                                    |
| `selfsubjectrulesreviews.authorization.k8s.io`  | `[]`                                   | `[]`           | `[create]`                                    |
| `configmaps`                                    | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `pods/log`                                      | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `pods`                                          | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `secrets`                                       | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `services`                                      | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `deployments.apps`                              | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `replicasets.apps`                              | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `statefulsets.apps`                             | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `ingresses.networking.k8s.io`                   | `[]`                                   | `[]`           | `[get list watch create update patch delete]` |
| `namespaces`                                    | `[]`                                   | `[]`           | `[get list watch]`                            |
| `clustertrustbundles.certificates.k8s.io`       | `[]`                                   | `[]`           | `[get list watch]`                            |
|                                                 | `[/.well-known/openid-configuration/]` | `[]`           | `[get]`                                       |
|                                                 | `[/.well-known/openid-configuration]`  | `[]`           | `[get]`                                       |
|                                                 | `[/api/*]`                             | `[]`           | `[get]`                                       |
|                                                 | `[/api]`                               | `[]`           | `[get]`                                       |
|                                                 | `[/apis/*]`                            | `[]`           | `[get]`                                       |
|                                                 | `[/apis]`                              | `[]`           | `[get]`                                       |
|                                                 | `[/healthz]`                           | `[]`           | `[get]`                                       |
|                                                 | `[/healthz]`                           | `[]`           | `[get]`                                       |
|                                                 | `[/livez]`                             | `[]`           | `[get]`                                       |
|                                                 | `[/livez]`                             | `[]`           | `[get]`                                       |
|                                                 | `[/openapi/*]`                         | `[]`           | `[get]`                                       |
|                                                 | `[/openapi]`                           | `[]`           | `[get]`                                       |
|                                                 | `[/openid/v1/jwks/]`                   | `[]`           | `[get]`                                       |
|                                                 | `[/openid/v1/jwks]`                    | `[]`           | `[get]`                                       |
|                                                 | `[/readyz]`                            | `[]`           | `[get]`                                       |
|                                                 | `[/readyz]`                            | `[]`           | `[get]`                                       |
|                                                 | `[/version/]`                          | `[]`           | `[get]`                                       |
|                                                 | `[/version/]`                          | `[]`           | `[get]`                                       |
|                                                 | `[/version]`                           | `[]`           | `[get]`                                       |
|                                                 | `[/version]`                           | `[]`           | `[get]`                                       |

## For each permission, justify why the pipeline needs it, or remove it.

Most of the rows above are not granted by our own role but rather are given by built in rules. As we understood the scope of this analysis task is to focus on permissions we gave and can remove if needed.
We also do not have permissions(at least me - Simon) to list ClusteRoleBindings and dig deeper to find out about the other rows.

Therefore this part is focused on the nine rows below

These have all the verbs there are: `get list watch create update patch delete`.

| resource                      | needed by the pipeline | needed verbs                              | removable verbs                     | why                                                                                                                          |
|-------------------------------|------------------------|-------------------------------------------|-------------------------------------|------------------------------------------------------------------------------------------------------------------------------|
| `configmaps`                  | yes                    | `get`, `create`, `patch`                  | `list`, `watch`, `update`, `delete` | `kubectl apply` creates and patches the ConfigMaps. No step lists, watches or deletes them.                                  |
| `secrets`                     | yes                    | `get`, `create`, `patch`                  | `list`, `watch`, `update`, `delete` | `kubectl apply` creates and patches `reddit-secrets`. Removing `list` and `delete` also limits what a stolen token could do. |
| `services`                    | yes                    | `get`, `create`, `patch`                  | `list`, `watch`, `update`, `delete` | `kubectl apply` creates and patches the Services.                                                                            |
| `ingresses.networking.k8s.io` | yes                    | `get`, `create`, `patch`                  | `list`, `watch`, `update`, `delete` | `kubectl apply` creates and patches the Ingress.                                                                             |
| `deployments.apps`            | yes                    | `get`, `list`, `watch`, `create`, `patch` | `update`, `delete`                  | `apply` creates and patches them, `rollout status` reads and watches them.                                                   |
| `statefulsets.apps`           | yes                    | `get`, `list`, `watch`, `create`, `patch` | `update`, `delete`                  | Same as Deployments, for the two databases.                                                                                  |
| `pods`                        | no                     | none                                      | all                                 | No pipeline step reads, creates or changes Pods. They are created by the Deployment and StatefulSet controllers.             |
| `pods/log`                    | no                     | none                                      | all                                 | No pipeline step reads logs.                                                                                                 |
| `replicasets.apps`            | no                     | none                                      | all                                 | ReplicaSets are created by the Deployment controller, the pipeline never touches them.                                       |

## Write what someone holding the CI token can do in your namespace. Can they read Secrets? Exec into Pods? Delete the database PVC?

### Can they read Secrets?

**Yes.** The Role gives `get` and `list` on `secrets`. A token holder can read `reddit-secrets`. With `create`, `update`, `patch` and `delete` they can also overwrite or remove Secrets.

### Can they exec into Pods?

**Not directly, but they can get the same result.** `pods/exec` is not in the list, so `kubectl exec` is refused.
However, the Role allows `create` on `pods` and `create` and `patch` on `deployments` and `statefulsets`.
A token holder can therefore start a new Pod with any image and a shell, mount or inject the Secrets, or change the image of an
existing Deployment.

### Can they delete the database PVC?

**No.** `persistentvolumeclaims` is not in the list, so the token cannot delete a PVC directly.
Deleting the database Pods or StatefulSets does not delete the data: the PVCs are kept and a new Pod mounts the same volume.
The token holder can still destroy the database data since the Role allows `delete` on `pods` and `statefulsets`.

### What else can they do?

- **Break availability:** delete Deployments, StatefulSets, Services, the Ingress and ConfigMaps in `ns-catatonics-staging`.
- **Redirect traffic:** change the Ingress or a Service so that requests go somewhere else.
- **Read logs:** `pods/log` allows reading the logs of all Pods.

## Remove at least one permission you don't need, and show the pipeline still passes.

### rbac before:

```text
apiVersion: rbac.authorization.k8s.io/v1
kind: Role
metadata:
  name: cicd-serviceaccount-role
  namespace: ns-catatonics-staging
rules:
  - apiGroups: [""]
    resources: ["pods", "pods/log", "configmaps", "secrets", "services"]               # does not include Services
    verbs: ["get", "list", "watch", "create", "update", "patch", "delete"]
  - apiGroups: ["apps"]
    resources: ["deployments", "replicasets", "statefulsets"]
    verbs: ["get", "list", "watch", "create", "update", "patch", "delete"]
  - apiGroups: [ "networking.k8s.io" ]
    resources: [ "ingresses" ]
    verbs: [ "get", "list", "watch", "create", "update", "patch", "delete" ]
```

### rbac after:

````text
apiVersion: rbac.authorization.k8s.io/v1
kind: Role
metadata:
  name: cicd-serviceaccount-role
  namespace: ns-catatonics-staging
rules:
  - apiGroups: [""]
    resources: ["configmaps", "services", "secrets"]
    verbs: ["get", "create", "patch"]
  - apiGroups: ["apps"]
    resources: ["deployments", "statefulsets"]
    verbs: ["get", "list", "watch", "create", "patch"]
  - apiGroups: ["networking.k8s.io"]
    resources: ["ingresses"]
    verbs: ["get", "create", "patch"]
````

### output of the apply command
````text
serviceaccount/cicd-serviceaccount unchanged
secret/cicd-serviceaccount-token unchanged
role.rbac.authorization.k8s.io/cicd-serviceaccount-role configured
rolebinding.rbac.authorization.k8s.io/cicd-serviceaccount-rolebinding unchanged
````

And the pipeline still runs.

## In two sentences, explain how this blast radius would change with a pull-based model such as ArgoCD.

With a pull-based model such as ArgoCD, the cluster credentials stay inside the cluster instead of in a GitLab variable, so a stolen CI token no longer gives direct access to the Kubernetes API. The risk moves to the Git repository (whoever can merge there can still change what is deployed, but only through a reviewable commit) and to the ArgoCD controller, whose permissions should be restricted to our namespace through an AppProject.
