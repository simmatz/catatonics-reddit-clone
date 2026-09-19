// Placeholder until reddit-api/Keycloak have real production URLs - no Dockerfile/deploy
// for reddit-app yet (see docs/project/techstack_and_structure.md). Fill in before shipping
// a production build; left obviously invalid on purpose so a forgotten config fails loudly
// instead of silently pointing at someone's localhost.
export const environment = {
  apiBaseUrl: 'TODO-set-production-api-base-url',
  keycloak: {
    url: 'TODO-set-production-keycloak-url',
    realm: 'reddit',
    clientId: 'reddit-app',
  },
};
