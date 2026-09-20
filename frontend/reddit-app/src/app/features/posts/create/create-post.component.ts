import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Router } from '@angular/router';
import { PostService } from '../post.service';

@Component({
  selector: 'app-create-post',
  imports: [FormsModule],
  templateUrl: './create-post.component.html',
  styleUrl: './create-post.component.scss',
})
export class CreatePostComponent {
  // Hardcoded subbredit ID as for now subreddit category functionality is yet not implemented.
  // TODO: Replace with selected subreddit when subreddit picker is implemented
  readonly allSubredditId = 1;

  authorName = '';
  title = '';
  body = null;
  subredditId = this.allSubredditId;

  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);

  private readonly postService = inject(PostService);
  private readonly router = inject(Router);

  onSubmit(form: NgForm): void {
    if (form.invalid || this.submitting()) {
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    this.postService
      .createPost({ authorName: this.authorName, title: this.title, body: this.body, subredditId: this.subredditId })
      .subscribe({
        next: () => {
          this.router.navigateByUrl('/');
        },
        error: (err: HttpErrorResponse) => {
          this.submitting.set(false);
          this.errorMessage.set(err.error?.message ?? 'Failed to create post. Please try again.');
        },
      });
  }
}
