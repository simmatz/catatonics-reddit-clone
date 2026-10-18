import { Component } from '@angular/core';
import {ButtonActionBase} from '../button-action-base';

@Component({
  imports: [],
  selector: 'app-logout-button',
  styleUrl: '../buttons.scss',
  templateUrl: './logout-button.component.html',
})
export class LogoutButton extends ButtonActionBase {}
