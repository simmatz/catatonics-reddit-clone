import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  imports: [RouterLink],
  selector: 'app-my-posts-button',
  styleUrl: '../buttons.scss',
  templateUrl: './my-posts-button.component.html',
})
export class MyPostsButton {}
