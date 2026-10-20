import {AfterViewInit, Component, ElementRef, inject, OnDestroy, signal, ViewChild,} from '@angular/core';
import {PostItemComponent} from './post-item/post-item.component';
import {PostService} from '../post.service';
import {PostResponse} from '../../../shared/models/post.model';

@Component({
  selector: 'app-post-list',
  imports: [PostItemComponent],
  templateUrl: './post-list.component.html',
  styleUrl: './post-list.component.scss',
})
export class PostListComponent implements AfterViewInit, OnDestroy {
  protected readonly posts = signal<PostResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly hasMore = signal(true);
  private readonly postService = inject(PostService);
  private nextCursor: string | null = null;
  private observer?: IntersectionObserver;

  @ViewChild('sentinel') private readonly sentinel?: ElementRef<HTMLElement>;

  ngAfterViewInit(): void {
    if (!this.sentinel) {
      return;
    }

    // Loads the first page as soon as the sentinel becomes visible, then
    // keeps loading subsequent pages as the user scrolls it back into view.
    this.observer = new IntersectionObserver((entries) => {
      if (entries[0].isIntersecting) {
        this.loadNextPage();
      }
    });
    this.observer.observe(this.sentinel.nativeElement);
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
  }

  protected retry(): void {
    this.loadNextPage();
  }

  protected removePrivatePost(postId: number): void {
    this.posts.update((current) => current.filter((post) => post.id !== postId));
  }

  private loadNextPage(): void {
    if (this.loading() || !this.hasMore()) {
      return;
    }

    this.loading.set(true);
    this.error.set(false);

    this.postService.listPosts(this.nextCursor).subscribe({
      next: (page) => {
        this.posts.update((current) => [...current, ...page.posts]);
        this.nextCursor = page.nextCursor;
        this.hasMore.set(page.hasMore);
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }
}
