import {HttpContextToken, HttpErrorResponse, HttpInterceptorFn} from '@angular/common/http';
import {inject} from '@angular/core';
import {catchError, throwError} from 'rxjs';
import {ErrorService} from '../services/error.service';

export const SILENT_ERRORS = new HttpContextToken<boolean>(() => false);

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const errorService = inject(ErrorService);

  return next(req).pipe(
      catchError((error: HttpErrorResponse) => {
        if (req.context.get(SILENT_ERRORS)) {
          return throwError(() => error);
        }

        const message =
            error.error?.message ||
            error.message ||
            'Something went wrong. Please try again.';

        errorService.show(message);

        return throwError(() => error);
      })
  );
};
