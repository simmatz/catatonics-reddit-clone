import { Component } from '@angular/core';
import {ButtonActionBase} from '../button-action-base';

@Component({
  selector: 'app-login-button',
  styleUrl: '../buttons.scss',
  templateUrl: './login-button.component.html',
})
export class LoginButton extends ButtonActionBase {}
