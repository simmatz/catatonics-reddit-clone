import { Component, inject, OnInit, signal } from '@angular/core';
import { PostService } from '../post.service';
import { PostResponse } from '../../../shared/models/post.model';
import { PostItemComponent } from '../list/post-item/post-item.component';

@Component({
  selector: 'app-my-posts',
  imports: [PostItemComponent],
  templateUrl: './my-posts.component.html',
  styleUrl: '../list/post-list.component.scss',
})
export class MyPostsComponent implements OnInit {
  protected readonly posts = signal<PostResponse[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);

  private readonly postService = inject(PostService);

  ngOnInit(): void {
    this.loadPosts();
  }

  protected loadPosts(): void {
    this.loading.set(true);
    this.error.set(false);

    this.postService.getMyPosts().subscribe({
      next: (posts) => {
        this.posts.set(posts);
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }
}
