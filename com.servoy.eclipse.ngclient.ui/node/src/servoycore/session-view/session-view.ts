import { ChangeDetectionStrategy, Component, OnInit, ChangeDetectorRef, inject } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';

import { ServoyService } from '../../ngclient/servoy.service';

@Component({
  selector: 'session-view',
  templateUrl: './session-view.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: true,
})
export class SessionView implements OnInit {
  private readonly http = inject(HttpClient);
  readonly servoyService = inject(ServoyService);
  private readonly sanitizer = inject(DomSanitizer);
  protected readonly cdRef = inject(ChangeDetectorRef);

  constructor() {}

  htmlString!: SafeHtml;

  ngOnInit() {
    const sessionProblem = this.servoyService.getSolutionSettings().sessionProblem();
    const headers = new HttpHeaders({
      'Content-Type': 'text/plain',
    });
    const request = this.http
      .get(sessionProblem.viewUrl, {
        headers,
        responseType: 'text',
      })
      .subscribe((res) => {
        // Replace placeholders but keep scripts intact
        const processedHtml = res.replace('{{redirectUrl}}', sessionProblem.redirectUrl!).replace('ng-href', 'href');

        // Parse into an inert <template> (scripts are not executed) instead of using a regexp to filter HTML,
        // so every script tag variant (e.g. "</script >", mixed case, extra attributes) is handled by the browser's own parser.
        const template = document.createElement('template');
        template.innerHTML = processedHtml;

        // Extract <script src> and remove them from the markup
        const externalScripts = Array.from(template.content.querySelectorAll('script[src]'));
        const scriptInfos = externalScripts.map((script) => ({ src: script.getAttribute('src')!, defer: script.hasAttribute('defer') }));
        externalScripts.forEach((script) => script.remove());

        // Bind safe markup
        this.htmlString = this.sanitizer.bypassSecurityTrustHtml(template.innerHTML);
        this.cdRef.detectChanges();

        // Re-inject external scripts with nonce
        for (const info of scriptInfos) {
          const script = document.createElement('script');
          script.setAttribute('nonce', sessionProblem.nonce!);
          script.src = info.src;
          if (info.defer) script.defer = true;
          document.body.appendChild(script);
        }
      });

    if (sessionProblem.redirectTimeout! >= 0) {
      window.setTimeout(function () {
        window.location.href = sessionProblem.redirectUrl!;
      }, sessionProblem.redirectTimeout! * 1000);
    }
  }
}
