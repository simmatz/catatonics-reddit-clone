import {Component, effect, inject, signal} from '@angular/core';
import {RouterLink, RouterOutlet} from '@angular/router';
import {KEYCLOAK_EVENT_SIGNAL, KeycloakEventType, ReadyArgs, typeEventArgs,} from 'keycloak-angular';
import {ErrorPopup} from './shared/components/error-popup/error-popup';
import {SignUpButton} from './shared/components/buttons/signup/signup-button.component';
import {LoginButton} from './shared/components/buttons/login/login-button.component';
import {LogoutButton} from './shared/components/buttons/logout/logout-button.component';
import {CreatePostButton} from './shared/components/buttons/create-post/create-post-button.component';
import {MyPostsButton} from './shared/components/buttons/my-posts/my-posts-button.component';
import {ChangePasswordButton} from './shared/components/buttons/change-password/change-password-button.component';

@Component({
  imports: [RouterLink, RouterOutlet, ErrorPopup, SignUpButton, LoginButton, LogoutButton, CreatePostButton, MyPostsButton, ChangePasswordButton],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly authenticated = signal(false);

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
}
