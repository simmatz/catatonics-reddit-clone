import {HttpClient, HttpContext, HttpParams} from '@angular/common/http';
import {inject, Injectable} from '@angular/core';
import {Observable} from 'rxjs';
import {environment} from '../../../environments/environment';
import {SILENT_ERRORS} from '../../core/interceptors/error.interceptor';
import {CreatePostRequest, PostPageResponse, PostResponse} from '../../shared/models/post.model';

@Injectable({providedIn: 'root'})
export class PostService {
  private readonly LIMIT_PARAM = 'limit';
  private readonly CURSOR_PARAM = 'cursor';

  private readonly http = inject(HttpClient);

  listPosts(cursor: string | null, limit = 20): Observable<PostPageResponse> {
    let params = new HttpParams().set(this.LIMIT_PARAM, limit);
    if (cursor) {
      params = params.set(this.CURSOR_PARAM, cursor);
    }

    return this.http.get<PostPageResponse>(`${environment.apiBaseUrl}/posts`, {params});
  }

  createPost(request: CreatePostRequest): Observable<PostResponse> {
    return this.http.post<PostResponse>(`${environment.apiBaseUrl}/posts`, request);
  }

  makePostPrivate(postId: number, isPrivate: boolean): Observable<PostResponse> {
    const params = new HttpParams().set('isPrivate', isPrivate);

    return this.http.patch<PostResponse>(
      `${environment.apiBaseUrl}/posts/${postId}/private`,
      {},
      {params}
    );
  }

  upvote(postId: number): Observable<{ count: number }> {
    return this.http.post<{ count: number }>(
        `${environment.apiBaseUrl}/posts/${postId}/vote/up`,
        {}
    );
  }

  downvote(postId: number): Observable<{ count: number }> {
    return this.http.post<{ count: number }>(
        `${environment.apiBaseUrl}/posts/${postId}/vote/down`,
        {}
    );
  }

  uploadPostImage(postId: number, file: File): Observable<void> {
    const formData = new FormData();
    formData.append('file', file);

    return this.http.post<void>(`${environment.apiBaseUrl}/posts/${postId}/image`, formData);
  }


  getPostImage(postId: number): Observable<Blob> {
    return this.http.get(`${environment.apiBaseUrl}/posts/${postId}/image`, {
      responseType: 'blob',
      context: new HttpContext().set(SILENT_ERRORS, true),
    });
  }

  getMyPosts(): Observable<PostResponse[]> {
    return this.http.get<PostResponse[]>(
      `${environment.apiBaseUrl}/posts/mine`
    );
  }
}
