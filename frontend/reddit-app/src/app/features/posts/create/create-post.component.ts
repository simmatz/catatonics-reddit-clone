import {HttpErrorResponse} from '@angular/common/http';
import {Component, inject, signal} from '@angular/core';
import {FormsModule, NgForm} from '@angular/forms';
import {Router} from '@angular/router';
import {PostService} from '../post.service';
import {validateImageFile} from '../../../shared/validators/image-file.validator';
import {containsHtml} from '../../../shared/validators/no-html.validator';

@Component({
  selector: 'app-create-post',
  imports: [FormsModule],
  templateUrl: './create-post.component.html',
  styleUrl: './create-post.component.scss',
})
export class CreatePostComponent {
  // Hardcoded subreddit ID as for now subreddit category functionality is yet not implemented.
  // TODO: Replace with selected subreddit when subreddit picker is implemented
  readonly allSubredditId = 1;

  title = '';
  body = null;
  subredditId = this.allSubredditId;
  anonymous = false;

  readonly selectedImage = signal<File | null>(null);
  readonly imageError = signal<string | null>(null);
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);

  private readonly postService = inject(PostService);
  private readonly router = inject(Router);

  onImageSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;

    if (!file) {
      this.selectedImage.set(null);
      this.imageError.set(null);
      return;
    }

    const error = validateImageFile(file);

    if (error) {
      this.selectedImage.set(null);
      this.imageError.set(error);
      input.value = '';
      return;
    }

    this.imageError.set(null);
    this.selectedImage.set(file);
  }

  onSubmit(form: NgForm): void {
    if (containsHtml(this.title) || containsHtml(this.body ?? '')) {
      this.errorMessage.set('HTML tags are not allowed');
      return;
    }

    if (form.invalid || this.submitting()) {
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    this.postService
        .createPost({title: this.title, body: this.body, subredditId: this.subredditId, anonymous: this.anonymous})
        .subscribe({
          next: (post) => {
            const image = this.selectedImage();
            if (!image) {
              this.router.navigateByUrl('/');
              return;
            }

            this.postService.uploadPostImage(post.id, image).subscribe({
              next: () => this.router.navigateByUrl('/'),
              error: (err: HttpErrorResponse) => {
                this.submitting.set(false);
                this.errorMessage.set(
                    err.error?.message ?? 'Post was created, but the image failed to upload.',
                );
              },
            });
          },
          error: (err: HttpErrorResponse) => {
            this.submitting.set(false);
            this.errorMessage.set(err.error?.message ?? 'Failed to create post. Please try again.');
          },
        });
  }
}
