import {Component, computed, inject, input, signal} from '@angular/core';
import Keycloak from 'keycloak-js';
import {PostResponse} from '../../../../shared/models/post.model';
import {PostService} from '../../post.service';

@Component({
  selector: 'app-post-item',
  templateUrl: './post-item.component.html',
  styleUrl: './post-item.component.scss',
})
export class PostItemComponent {

  readonly post = input.required<PostResponse>();
  readonly voteCount = signal<number | null>(null);
  readonly voting = signal(false);

  private readonly postService = inject(PostService);
  private readonly keycloak = inject(Keycloak);
  readonly authenticated = signal(this.keycloak.authenticated);

  readonly imageUrl = computed(() =>
      this.post().hasImage ? this.postService.getPostImageUrl(this.post().id) : null,
  );

  upvote(): void {
    if (!this.keycloak.authenticated) return;
    if (this.voting()) return;

    this.voting.set(true);
    this.postService.upvote(this.post().id).subscribe({
      next: (response) => {
        this.voteCount.set(response.count);
        this.voting.set(false);
      },
      error: (error) => {
        console.error('Upvote failed:', error);
        this.voting.set(false);
      },
    });
  }

  downvote(): void {
    if (!this.keycloak.authenticated) return;
    if (this.voting()) return;

    this.voting.set(true);
    this.postService.downvote(this.post().id).subscribe({
      next: (response) => {
        this.voteCount.set(response.count);
        this.voting.set(false);
      },
      error: (error) => {
        console.error('Downvote failed:', error);
        this.voting.set(false);
      },
    });
  }
}
