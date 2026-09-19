import {signal} from '@angular/core';
import {TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {KEYCLOAK_EVENT_SIGNAL, KeycloakEvent, KeycloakEventType} from 'keycloak-angular';
import Keycloak from 'keycloak-js';
import {App} from './app';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([]),
        {
          provide: Keycloak,
          useValue: {login: () => undefined, logout: () => undefined, register: () => undefined},
        },
        {
          provide: KEYCLOAK_EVENT_SIGNAL,
          useValue: signal<KeycloakEvent>({type: KeycloakEventType.Ready, args: false}),
        },
      ],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('should show sign up and log in buttons when not authenticated', () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const compiled = fixture.nativeElement as HTMLElement;
    const buttonLabels = Array.from(compiled.querySelectorAll('button')).map(
        (button) => button.textContent,
    );

    expect(buttonLabels).toEqual([
      expect.stringContaining('Sign Up'),
      expect.stringContaining('Log In'),
    ]);
  });
});
