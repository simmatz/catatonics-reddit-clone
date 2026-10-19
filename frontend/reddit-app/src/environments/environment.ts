// Production: API and Keycloak are served from the same origin behind Traefik
// (/api/v1 and /auth), so no domain is baked into the build.
export const environment = {
  apiBaseUrl: '/api/v1',
  wsUrl: `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/api/v1/ws`,
  keycloak: {
    url: `${window.location.origin}/auth`,
    realm: 'reddit',
    clientId: 'reddit-app',
  },
};
