import {Component, output} from '@angular/core';
import {SignUpButton} from '../buttons/signup/signup-button.component';
import {LoginButton} from '../buttons/login/login-button.component';

@Component({
  imports: [SignUpButton, LoginButton],
  selector: 'app-login-modal',
  styleUrl: './login-modal.component.scss',
  templateUrl: './login-modal.component.html',
})
export class LoginModalComponent {
  login = output<void>();
  signup = output<void>();
  closed = output<void>();
}
