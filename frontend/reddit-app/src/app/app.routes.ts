import {Routes} from '@angular/router';
import {authGuard} from './core/guards/auth.guard';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
        import('./features/posts/list/post-list.component').then((m) => m.PostListComponent),
  },
  {
    path: 'create',
    loadComponent: () =>
        import('./features/posts/create/create-post.component').then((m) => m.CreatePostComponent),
    canActivate: [authGuard],
  },
  {
    path: 'my-posts',
    loadComponent: () =>
      import('./features/posts/my-posts/my-posts.component')
        .then((m) => m.MyPostsComponent),
    canActivate: [authGuard],
  },
];
