import {inject, Injectable} from '@angular/core';
import Keycloak from 'keycloak-js';
import {Subject} from 'rxjs';
import {Client, IMessage} from '@stomp/stompjs';
import {environment} from '../../../environments/environment';

export interface PostEvent {
  eventType: 'VOTE' | 'CREATED' | 'HIDDEN',
  postId: number,
  voteCount: number | null
}

@Injectable({providedIn: 'root'})
export class PostLiveService {
  private readonly keycloak = inject(Keycloak);
  private readonly eventsSubject = new Subject<PostEvent>();
  private readonly reconnectedSubject = new Subject<void>();
  private readonly PUBLIC_TOPIC = '/topic/posts';
  private readonly PRIVATE_TOPIC = '/user/queue/posts';

  private connectedBefore = false;

  readonly events$ = this.eventsSubject.asObservable();
  readonly reconnected$ = this.reconnectedSubject.asObservable();

  private readonly client = new Client({
    brokerURL: environment.wsUrl,
    reconnectDelay: 5000,
    beforeConnect: async (client) => {
      const token = this.keycloak.authenticated ? this.keycloak.token : undefined;
      client.connectHeaders = token ? {Authorization: `Bearer ${token}`} : {};
    },
    onConnect: () => {
      const handler = (m: IMessage) => this.eventsSubject.next(JSON.parse(m.body));
      this.client.subscribe(this.PUBLIC_TOPIC, handler);

      if (this.keycloak.authenticated) {
        this.client.subscribe(this.PRIVATE_TOPIC, handler);
      }

      if (this.connectedBefore) {
        this.reconnectedSubject.next();
        this.connectedBefore = true;
      }
    }
  });

  connect(): void {
    this.client.activate();
  }

  disconnect(): void {
    this.client.deactivate();
  }
}
