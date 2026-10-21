import {Component} from '@angular/core';
import {ButtonActionBase} from '../button-action-base';

@Component({
  selector: 'app-change-password-button',
  styleUrl: '../buttons.scss',
  templateUrl: './change-password-button.component.html',
})
export class ChangePasswordButton extends ButtonActionBase {}
