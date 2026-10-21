export interface CreatePostRequest {
  title: string;
  body: string | null;
  subredditId: number;
  anonymous: boolean;
}

export interface PostResponse {
  id: number;
  title: string;
  body: string;
  authorId: string | null;
  authorName: string;
  subredditName: string;
  voteCount: number;
  hasImage: boolean;
  isPrivate: boolean;
  createdAt: string;
  isOwner: boolean;
}

export interface PostPageResponse {
  posts: PostResponse[];
  nextCursor: string | null;
  hasMore: boolean;
}
