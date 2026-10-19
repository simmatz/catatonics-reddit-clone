import {AfterViewInit, Component, ElementRef, inject, OnDestroy, signal, ViewChild,} from '@angular/core';
import {PostItemComponent} from './post-item/post-item.component';
import {PostService} from '../post.service';
import {PostResponse} from '../../../shared/models/post.model';
import {PostLiveService} from '../../../core/services/post-live.service';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';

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
  protected readonly newPostsCount = signal(0);

  private readonly postService = inject(PostService);
  private readonly postLiveService = inject(PostLiveService);
  private nextCursor: string | null = null;
  private observer?: IntersectionObserver;

  @ViewChild('sentinel') private readonly sentinel?: ElementRef<HTMLElement>;

  constructor() {
    this.postLiveService.connect();
    this.postLiveService.events$.pipe(takeUntilDestroyed()).subscribe(e => {
      switch (e.eventType) {
        case 'VOTE':
          this.posts.update(list => list.map(p => p.id === e.postId ? {...p, voteCount: e.voteCount!} : p));
          break;
        case 'HIDDEN':
          this.posts.update(list => list.filter(p => p.id !== e.postId));
          break;
        case 'CREATED':
          this.newPostsCount.update(n => n + 1);
          break;
      }
    });
    this.postLiveService.reconnected$.pipe(takeUntilDestroyed()).subscribe(() => this.reload());
  }

  showNewPosts(): void {
    this.newPostsCount.set(0);
    this.reload();
    window.scrollTo({top: 0, behavior: 'smooth'});
  }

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

  private reload(): void {
    this.nextCursor = null;
    this.posts.set([]);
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
