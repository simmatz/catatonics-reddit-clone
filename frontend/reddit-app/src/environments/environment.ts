// Production: API and Keycloak are served from the same origin behind Traefik
// (/api/v1 and /auth), so no domain is baked into the build.
export const environment = {
  apiBaseUrl: '/api/v1',
  keycloak: {
    url: `${window.location.origin}/auth`,
    realm: 'reddit',
    clientId: 'reddit-app',
  },
};
