import {Component, inject} from '@angular/core';
import {ErrorService} from '../../../core/services/error.service';

@Component({
  selector: 'app-error-popup',
  standalone: true,
  templateUrl: './error-popup.html',
  styleUrl: './error-popup.scss',
})
export class ErrorPopup {
  readonly errorService = inject(ErrorService);
}
