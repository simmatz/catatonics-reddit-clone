import {AfterViewInit, Component, ElementRef, inject, OnDestroy, signal, ViewChild,} from '@angular/core';
import {PostItemComponent} from './post-item/post-item.component';
import {PostService} from '../post.service';
import {PostResponse} from '../../../shared/models/post.model';
import {PostLiveService} from '../../../core/services/post-live.service';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {Subscription} from 'rxjs';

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
  private topObserver?: IntersectionObserver;
  private pageSubscription?: Subscription;
  private atTop = true;

  @ViewChild('bottomSentinel') private readonly bottomSentinel?: ElementRef<HTMLElement>;
  @ViewChild('topSentinel') private readonly topSentinel?: ElementRef<HTMLElement>;

  constructor() {
    this.postLiveService.connect();
    this.postLiveService.events$.pipe(takeUntilDestroyed()).subscribe(e => {
      switch (e.eventType) {
        case 'VOTE':
          this.posts.update((list) =>
            list.map((p) => (p.id === e.postId ? { ...p, voteCount: e.voteCount! } : p)),
          );
          break;
        case 'HIDDEN':
          this.posts.update((list) => list.filter((p) => p.id !== e.postId));
          break;
        case 'PUBLISHED':
        case 'CREATED':
          if (this.posts().some((p) => p.id === e.postId)) {
            break;
          }
          if (this.atTop) {
            this.refreshFeed();
          } else {
            this.newPostsCount.update((n) => n + 1);
          }
          break;
        case 'IMAGE_UPLOADED':
          this.posts.update(list => list.map(p => p.id === e.postId ? {...p, hasImage: true} : p));
          break;
      }
    });
    this.postLiveService.reconnected$.pipe(takeUntilDestroyed()).subscribe(() => this.reload());
  }

  showNewPosts(): void {
    this.refreshFeed();
    window.scrollTo({top: 0, behavior: 'smooth'});
  }

  ngAfterViewInit(): void {
    this.observeBottom();
    this.observeTop();
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
    this.topObserver?.disconnect();
    this.pageSubscription?.unsubscribe();
  }

  protected retry(): void {
    this.loadNextPage();
  }

  private refreshFeed(): void {
    this.newPostsCount.set(0);
    this.reload();
  }

  private observeBottom(): void {
    if (!this.bottomSentinel) {
      return;
    }

    this.observer = new IntersectionObserver((entries) => {
      if (entries[0].isIntersecting) {
        this.loadNextPage();
      }
    });
    this.observer.observe(this.bottomSentinel.nativeElement);
  }

  private observeTop(): void {
    if (!this.topSentinel) {
      return;
    }

    this.topObserver = new IntersectionObserver(
      (entries) => {
        this.atTop = entries[0].isIntersecting;
        if (this.atTop && this.newPostsCount() > 0) {
          this.refreshFeed();
        }
      },
      {rootMargin: '120px 0px 0px 0px'},
    );
    this.topObserver.observe(this.topSentinel.nativeElement);
  }

  private reload(): void {
    this.pageSubscription?.unsubscribe();
    this.loading.set(false);
    this.nextCursor = null;
    this.hasMore.set(true);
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

    const cursor = this.nextCursor;
    this.pageSubscription = this.postService.listPosts(cursor).subscribe({
      next: (page) => {
        this.posts.update((current) => cursor === null ? page.posts : [...current, ...page.posts]);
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
