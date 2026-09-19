import {Component, input} from '@angular/core';
import {PostResponse} from '../../../../shared/models/post.model';

@Component({
  selector: 'app-post-item',
  templateUrl: './post-item.component.html',
  styleUrl: './post-item.component.scss',
})
export class PostItemComponent {
  readonly post = input.required<PostResponse>();
}
