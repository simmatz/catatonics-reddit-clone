import {inject} from '@angular/core';
import Keycloak from 'keycloak-js';

export class ButtonActionBase {
  private readonly keycloak = inject(Keycloak);

  protected login(): void {
    void this.keycloak.login({ redirectUri: window.location.origin + '/' });
  }

  protected signUp(): void {
    void this.keycloak.register({ redirectUri: window.location.origin + '/' });
  }

  protected logout(): void {
    void this.keycloak.logout({ redirectUri: window.location.origin + '/' });
  }

  protected changePassword(): void {
    void this.keycloak.login({
      action: 'UPDATE_PASSWORD',
      prompt: 'login',
      maxAge: 0,
      redirectUri: window.location.origin + '/',
    });
  }
}
