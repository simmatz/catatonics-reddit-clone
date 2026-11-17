# Kubernetes Deployment

The application runs in the course Kubernetes cluster in the namespace `ns-catatonics-staging`.
Production now sits on Kubernetes ([deployment.md](deployment.md)).

Deployment is handled automatically via **GitLab CI/CD** on the `main` branch, but **manual deployment** from a local developer computer is fully supported as a fallback and for local testing.

For now the application is opened with `kubectl port-forward`; Ingress and HTTPS come later.

## Automated Deployment (GitLab CI/CD)

Whenever changes are pushed to `main` involving infrastructure (`infra/`), the GitLab CI/CD pipeline automatically triggers the deployment job (`deploy_k8s`).

### How it works:
1. **Authentication:** The pipeline uses a base64-encoded `KUBECONFIG` secret variable stored in GitLab CI/CD settings to configure access to the cluster via a dedicated `cicd-serviceaccount`.
2. **Dynamic Secrets:** Sensitive passwords and credentials are injected securely via GitLab CI/CD variables and created dynamically during the pipeline run.
3. **Execution:** The automated pipeline runs `infra/scripts/deploy-k8s.sh` to apply ConfigMaps and updated manifests using the commit SHAs (`API_TAG` and `APP_TAG`) as image tags.

---

## What runs in the cluster

| Component            | Kind        | Image                            | Port               | Storage    |
|----------------------|-------------|----------------------------------|--------------------|------------|
| `reddit-db`          | StatefulSet | `postgres:18.6`                  | 5432               | `emptyDir` |
| `reddit-keycloak-db` | StatefulSet | `postgres:18.6`                  | 5432               | `emptyDir` |
| `silo`               | Deployment  | `pgsty/silo`                     | 9000               | `emptyDir` |
| `reddit-keycloak`    | Deployment  | `quay.io/keycloak/keycloak:26.8` | 8080 (9000 health) | -          |
| `reddit-api`         | Deployment  | our `reddit-api` image           | 8081               | -          |
| `reddit-app`         | Deployment  | our `reddit-app` image (nginx)   | 80                 | -          |

Every component has a Service with the same name (the databases use headless Services). The Services are reachable only inside the cluster.

How a request travels:

```text
browser -> kubectl port-forward (localhost:8080) -> reddit-app (nginx)
                                                     ├── /                                       -> frontend files
                                                     ├── /api/v1 (also the WebSocket /api/v1/ws) -> reddit-api
                                                     └── /auth/realms/reddit, /auth/resources    -> reddit-keycloak
```

The nginx config with this routing exists only in Kubernetes (`infra/k8s/reddit-app-nginx-configmap.yaml`).
The image itself keeps its normal `nginx.conf`, because on the VM Traefik does the routing.
Like on the VM, the Keycloak admin console and the `master` realm are not reachable.

**`emptyDir` means the data is lost when a pod restarts.** `reddit-api` creates the database schema and the image bucket again,
Keycloak imports the realm again, but registered users, posts and images are gone.

## One-time setup (Manual / Local fallback)

1. Install `kubectl` and the `kubelogin` plugin (macOS: `brew install kubectl kubelogin`).
2. Put the shared course kubeconfig into `~/.kube/config` (it is on the week 9 course page).
   The first `kubectl` command opens a browser to log in with the University of Tartu account.
3. Make our namespace the default, so `-n` is not needed:

   ```bash
   kubectl config set-context --current --namespace=ns-catatonics-staging
   ```

4. Give the cluster access to our GitLab registry. Create a deploy token in GitLab (Settings -> Repository -> Deploy tokens,
   scope `read_registry` only), then save it as the secret `gitlab-registry`. `read -s` keeps the token out of the shell history:

   ```bash
   read -s TOKEN
   kubectl create secret docker-registry gitlab-registry --docker-server=registry.gitlab.cs.ut.ee --docker-username='<deploy token username>' --docker-password="$TOKEN"
   unset TOKEN
   ```

Check: `kubectl auth can-i create deployments` answers `yes`.

## Files

| File                                    | What it is                                                                                                          |
|-----------------------------------------|---------------------------------------------------------------------------------------------------------------------|
| `infra/k8s/*.yaml`                      | manifests. They contain the placeholders `__API_TAG__`, `__APP_TAG__` and `__APP_ORIGIN__`                          |
| `infra/scripts/generate-k8s-secrets.sh` | creates `infra/k8s/reddit-secrets.local.yaml` with random passwords. An existing file is kept                       |
| `infra/scripts/deploy-k8s-man.sh`       | applies the local secret file, builds ConfigMaps, fills placeholders, and applies manifests manually                |

Do not run `kubectl apply -f infra/k8s/` directly: the placeholders would stay in the manifests.

Where the configuration comes from:

| Object                            | Contains                                             | Source                                                                                       |
|-----------------------------------|------------------------------------------------------|----------------------------------------------------------------------------------------------|
| Secret `reddit-secrets`           | database passwords, Keycloak admin, Silo credentials | `generate-k8s-secrets.sh` (the file is ignored by git) or GitLab CI/CD secrets               |
| Secret `gitlab-registry`          | deploy token for pulling our images                  | created once by hand (see above)                                                             |
| ConfigMap `reddit-db-init`        | `init-roles.sh` (database roles and schema)          | `infra/postgres/init-roles.sh`                                                               |
| ConfigMap `reddit-keycloak-realm` | realm `reddit`                                       | `infra/keycloak/realm-reddit-prod.json`, with `https://${APP_HOST}` replaced by `APP_ORIGIN` |
| ConfigMap `reddit-app-nginx`      | nginx config for Kubernetes                          | `infra/k8s/reddit-app-nginx-configmap.yaml`                                                  |

## Manual Deployment (Fallback & Local Testing)

All commands run from the repository root. Use `deploy-k8s-man.sh` when deploying manually from your developer machine.

1. Create the local secrets (only the first time, an existing file is kept):

   ```bash
   bash infra/scripts/generate-k8s-secrets.sh
   ```

2. Choose the image tags. Open the Container Registry of the GitLab project, then `reddit-api` and `reddit-app`.
   The tag is the 8-character commit SHA, for example `f4af1488`. Do not take the "Digest" value next to it.
   CI builds an image only for `main` commits that changed that component, so the two tags can differ.

3. Check everything without creating anything:

   ```bash
   API_TAG=<api tag> APP_TAG=<app tag> APPLY_ARGS=--dry-run=server bash infra/scripts/deploy-k8s-man.sh
   ```

4. Deploy manually:

   ```bash
   API_TAG=<api tag> APP_TAG=<app tag> bash infra/scripts/deploy-k8s-man.sh
   ```

5. Watch the pods until all are `Running` and `1/1` (Ctrl+C to stop):

   ```bash
   kubectl get pods -w
   ```

   The databases, Silo and the frontend are ready in about 20 seconds. Keycloak and `reddit-api` need 1-3 minutes.
   Failed startup or readiness probes of Keycloak in the first minutes and one or two restarts of `reddit-api` are normal.

6. Open the application:

   ```bash
   kubectl port-forward svc/reddit-app 8080:80
   ```

   Then open http://localhost:8080. The local port has to be 8080, because Keycloak and the realm use `APP_ORIGIN`,
   which is `http://localhost:8080` by default. For another port, deploy with `APP_ORIGIN=http://localhost:<port>`.

## Resources and quota

The namespace has the quota `managed-quota`: `limits.cpu` 2, `limits.memory` 6Gi, `requests.storage` 20Gi.

- Every container must have `requests` and `limits` for CPU and memory, otherwise its pods are not created (`FailedCreate`).
- The CPU limits add up to 1500m. 500m stay free on purpose: when a Deployment is updated, the new pod starts before the old one stops,
  and both have to fit into the quota for a moment.

Current usage:

```bash
kubectl describe resourcequota managed-quota
```

## Troubleshooting

| Problem                                      | Check                                         | Usual cause                                                                   |
|----------------------------------------------|-----------------------------------------------|-------------------------------------------------------------------------------|
| `ImagePullBackOff`, `not found`              | `kubectl describe pod <name>`                 | wrong tag (Digest instead of tag, or no image for that commit)                |
| `ImagePullBackOff`, `401 Unauthorized`       | `kubectl get secret gitlab-registry`          | wrong or missing deploy token secret                                          |
| pods not created, `exceeded quota`           | `kubectl get events --sort-by=.lastTimestamp` | the limits do not fit into the quota, see above                               |
| `CreateContainerConfigError`                 | `kubectl describe pod <name>`                 | the secret `reddit-secrets` or a ConfigMap is missing                         |
| Keycloak stays `0/1` for more than 5 minutes | `kubectl logs deploy/reddit-keycloak`         | database connection or realm import problem                                   |
| `reddit-api` keeps restarting                | `kubectl logs deploy/reddit-api --previous`   | database, Keycloak or Silo not reachable                                      |
| login says "Invalid redirect uri"            | -                                             | the port-forward does not use local port 8080, or `APP_ORIGIN` does not match |

## Start over

Removes everything the deploy created (the secret `gitlab-registry` stays, the data in `emptyDir` is lost):

```bash
kubectl delete deployment reddit-api reddit-app reddit-keycloak silo
kubectl delete statefulset reddit-db reddit-keycloak-db
kubectl delete service reddit-api reddit-app reddit-keycloak reddit-keycloak-db reddit-db silo
kubectl delete configmap reddit-db-init reddit-keycloak-realm reddit-app-nginx
```

Then start again from step 4.
