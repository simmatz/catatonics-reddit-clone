import {Component, effect, inject, signal} from '@angular/core';
import {RouterLink, RouterOutlet} from '@angular/router';
import Keycloak from 'keycloak-js';
import {KEYCLOAK_EVENT_SIGNAL, KeycloakEventType, ReadyArgs, typeEventArgs,} from 'keycloak-angular';
import {ErrorPopup} from './shared/components/error-popup/error-popup';

@Component({
  imports: [RouterLink, RouterOutlet, ErrorPopup],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly authenticated = signal(false);
  private readonly keycloak = inject(Keycloak);

  constructor() {
    const keycloakSignal = inject(KEYCLOAK_EVENT_SIGNAL);

    effect(() => {
      const keycloakEvent = keycloakSignal();

      if (keycloakEvent.type === KeycloakEventType.Ready) {
        this.authenticated.set(typeEventArgs<ReadyArgs>(keycloakEvent.args));
      }

      if (keycloakEvent.type === KeycloakEventType.AuthLogout) {
        this.authenticated.set(false);
      }
    });
  }

  protected login(): void {
    void this.keycloak.login({redirectUri: window.location.origin + '/'});
  }

  protected signUp(): void {
    void this.keycloak.register({redirectUri: window.location.origin + '/'});
  }

  protected logout(): void {
    void this.keycloak.logout({redirectUri: window.location.origin + '/'});
  }
}
