import { ApplicationConfig } from '@angular/core';
import { provideRouter, withHashLocation } from '@angular/router';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { routes } from './app.routes';
import { ownerInterceptor } from './api.service';

// Hash routing so the built app can be served from Spring's static folder without server-side fallback rules.
export const appConfig: ApplicationConfig = {
  providers: [provideRouter(routes, withHashLocation()), provideHttpClient(withInterceptors([ownerInterceptor]))]
};
