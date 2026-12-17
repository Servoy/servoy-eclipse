import { bootstrapApplication } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { provideHttpClient, withInterceptorsFromDi, withXhr } from '@angular/common/http';
import { provideAnimations } from '@angular/platform-browser/animations';
import { provideZonelessChangeDetection, provideCheckNoChangesConfig, enableProdMode, isDevMode } from '@angular/core';

import { AppComponent } from './app/app.component';
import { APP_ROUTES } from './app/app.routes';
import { environment } from './environments/environment';
import { provideAgGrid } from './servoycore/ag-grid-initializer';

if (environment.production) {
  enableProdMode();
}

bootstrapApplication(AppComponent, {
  providers: [
    provideRouter(APP_ROUTES),
    // SVY-21841: withXhr() is required. Angular 22 defaults HttpClient to the fetch backend, which emits no upload progress events,
    // so the progress bar of plugins.file.showFileOpenDialog (file-upload-window) stays at 0. HttpClient has no per-request backend
    // switch, so this applies to ALL HttpClient calls of the NG client (and of web packages injecting the root HttpClient).
    // If it is dropped: give the upload its own HttpClient on the XHR backend (e.g. a child injector providing HttpXhrBackend) and
    // keep progress/errorText/isUploading of the upload dialog as signals, because the app runs zoneless.
    provideHttpClient(withXhr(), withInterceptorsFromDi()),
    provideAnimations(),
    provideZonelessChangeDetection(),
    provideAgGrid(),
    ...(isDevMode() ? [provideCheckNoChangesConfig({ exhaustive: true, interval: 500 })] : []),
  ],
}).catch((err) => console.log(err));
