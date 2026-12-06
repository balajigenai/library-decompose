import { Component, Input } from '@angular/core';

/** Colour is never the only signal: the text always carries the status. */
@Component({
  selector: 'app-badge',
  standalone: true,
  template: `<span class="badge" [class]="tone">{{ label }}</span>`
})
export class BadgeComponent {
  @Input() value: string | null | undefined = '';
  get label() { return (this.value ?? '-').replace(/_/g, ' '); }
  get tone() {
    switch (this.value) {
      case 'COMPLETED': case 'SUCCESS': case 'IDENTICAL': case 'SIMILAR': case 'COMPILED': case 'ACCEPTED': case 'CONFIRMED': case 'RESOLVED': return 'ok';
      case 'PARTIAL_SUCCESS': case 'PARTIAL': case 'HIGH': case 'MEDIUM': case 'PROBABLE': case 'BUNDLED': case 'CANCEL_REQUESTED': case 'NOT_VERIFIED': case 'KEPT_ORIGINAL': return 'warn';
      case 'FAILED': case 'LOW': case 'MISSING': case 'UNRESOLVED': case 'CONFLICT': case 'NOT_IN_REPOSITORY': case 'CANCELLED': return 'bad';
      default: return 'neutral';
    }
  }
}
