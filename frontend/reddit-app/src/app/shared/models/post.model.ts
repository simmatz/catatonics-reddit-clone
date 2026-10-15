export interface CreatePostRequest {
  title: string;
  body: string | null;
  subredditId: number;
}

export interface PostResponse {
  id: number;
  title: string;
  body: string;
  authorId: string;
  authorName: string;
  subredditName: string;
  voteCount: number;
  hasImage: boolean;
  createdAt: string;
}

export interface PostPageResponse {
  posts: PostResponse[];
  nextCursor: string | null;
  hasMore: boolean;
}
