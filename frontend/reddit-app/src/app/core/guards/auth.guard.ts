import {inject} from '@angular/core';
import {ActivatedRouteSnapshot, CanActivateFn, Router, RouterStateSnapshot,} from '@angular/router';
import {AuthGuardData, createAuthGuard} from 'keycloak-angular';

const canActivateIfAuthenticated = async (
    _route: ActivatedRouteSnapshot,
    _state: RouterStateSnapshot,
    authData: AuthGuardData,
) => {
  if (authData.authenticated) {
    return true;
  }

  return inject(Router).parseUrl('/');
};

export const authGuard = createAuthGuard<CanActivateFn>(canActivateIfAuthenticated);
