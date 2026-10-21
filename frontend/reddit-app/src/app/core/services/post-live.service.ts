import {Injectable} from '@angular/core';
import {Subject} from 'rxjs';
import {Client, IMessage} from '@stomp/stompjs';
import {environment} from '../../../environments/environment';

export interface PostEvent {
  eventType: 'VOTE' | 'CREATED' | 'HIDDEN' | 'IMAGE_UPLOADED' | 'PUBLISHED',
  postId: number,
  voteCount: number | null
}

@Injectable({providedIn: 'root'})
export class PostLiveService {
  private readonly eventsSubject = new Subject<PostEvent>();
  private readonly reconnectedSubject = new Subject<void>();

  readonly events$ = this.eventsSubject.asObservable();
  readonly reconnected$ = this.reconnectedSubject.asObservable();

  private connectedBefore = false;

  private readonly PUBLIC_TOPIC = '/topic/posts';
  private readonly client = new Client({
    brokerURL: environment.wsUrl,
    reconnectDelay: 5000,
    onConnect: () => {
      console.log('WebSocket connected!');
      const handler = (m: IMessage) => this.eventsSubject.next(JSON.parse(m.body));
      this.client.subscribe(this.PUBLIC_TOPIC, handler);

      if (this.connectedBefore) {
        this.reconnectedSubject.next();
      }
      this.connectedBefore = true;
    }
  });

  connect(): void {
    console.log('Trying to connect to WebSocket...');
    this.client.activate();
  }
}
