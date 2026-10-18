import { Component } from '@angular/core';
import {RouterLink} from '@angular/router';

@Component({
  imports: [
    RouterLink
  ],
  selector: 'app-create-post-button',
  styleUrl: '../buttons.scss',
  templateUrl: './create-post-button.component.html',
})
export class CreatePostButton {}
