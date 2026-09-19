export interface PostResponse {
  id: number;
  title: string;
  body: string;
  authorId: string;
  subredditName: string;
  voteCount: number;
  createdAt: string;
}

export interface PostPageResponse {
  posts: PostResponse[];
  nextCursor: string | null;
  hasMore: boolean;
}
