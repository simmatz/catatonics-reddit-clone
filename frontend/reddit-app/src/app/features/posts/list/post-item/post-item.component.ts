import {Component, computed, effect, inject, input, linkedSignal, output, signal} from '@angular/core';
import Keycloak from 'keycloak-js';
import {PostResponse} from '../../../../shared/models/post.model';
import {PostService} from '../../post.service';
import {LoginModalComponent} from '../../../../shared/components/login-modal/login-modal.component';

@Component({
  selector: 'app-post-item',
  templateUrl: './post-item.component.html',
  styleUrl: './post-item.component.scss',
  imports: [
    LoginModalComponent
  ]
})
export class PostItemComponent {
  readonly post = input.required<PostResponse>();
  readonly madePrivate = output<number>();

  readonly currentVoteCount = linkedSignal(() => this.post().voteCount);
  readonly voting = signal(false);
  readonly showLoginModal = signal(false);
  readonly makingPrivate = signal(false);
  private readonly privateChanged = signal<boolean | null>(null);
  readonly isPrivate = computed(() =>
    this.privateChanged() ?? this.post().isPrivate
  );

  private readonly postService = inject(PostService);
  protected readonly keycloak = inject(Keycloak);


  readonly imageUrl = signal<string | null>(null);

  private readonly imagePostId = computed(() => (this.post().hasImage ? this.post().id : null));

  readonly isAuthor = computed(
      () => this.keycloak.authenticated && this.post().isOwner,
  );

  constructor() {
    effect((onCleanup) => {
      const postId = this.imagePostId();
      if (postId === null) {
        return;
      }

      let objectUrl: string | null = null;
      const subscription = this.postService.getPostImage(postId).subscribe({
        next: (image) => {
          objectUrl = URL.createObjectURL(image);
          this.imageUrl.set(objectUrl);
        },
        error: () => this.imageUrl.set(null),
      });

      onCleanup(() => {
        subscription.unsubscribe();
        if (objectUrl) {
          URL.revokeObjectURL(objectUrl);
        }
        this.imageUrl.set(null);
      });
    });
  }

  upvote(): void {
    if (!this.keycloak.authenticated) {
      this.showLoginModal.set(true);
      return;
    }

    if (this.voting()) return;

    this.voting.set(true);
    this.postService.upvote(this.post().id).subscribe({
      next: (response) => {
        this.currentVoteCount.set(response.count);
        this.voting.set(false);
      },
      error: (error) => {
        console.error('Upvote failed:', error);
        this.voting.set(false);
      },
    });
  }

  downvote(): void {
    if (!this.keycloak.authenticated) {
      this.showLoginModal.set(true);
      return;
    }

    if (this.voting()) return;

    this.voting.set(true);
    this.postService.downvote(this.post().id).subscribe({
      next: (response) => {
        this.currentVoteCount.set(response.count);
        this.voting.set(false);
      },
      error: (error) => {
        console.error('Downvote failed:', error);
        this.voting.set(false);
      },
    });
  }

  makePrivate(): void {
    if (!this.isAuthor() || this.makingPrivate()) return;

    const newVisibility = !this.isPrivate();
    this.makingPrivate.set(true);

    this.postService.makePostPrivate(this.post().id, newVisibility).subscribe({
      next: () => {
        this.privateChanged.set(newVisibility);
        this.makingPrivate.set(false);

        if (newVisibility) {
          this.madePrivate.emit(this.post().id);
        }
      },
      error: (error) => {
        console.error('Changing post visibility failed:', error);
        this.makingPrivate.set(false);
      },
    });
  }
}
