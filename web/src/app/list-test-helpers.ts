import { BehaviorSubject } from 'rxjs';
import { Params, ParamMap, Router, convertToParamMap } from '@angular/router';

/** A fake address bar for component tests: Router.navigate merges query params and re-emits them like the real router would. */
export class FakeAddress {
  readonly params$ = new BehaviorSubject<ParamMap>(convertToParamMap({}));
  readonly navigations: { queryParams: Params; replaceUrl: boolean }[] = [];
  private current: Record<string, string> = {};

  constructor(initial: Record<string, string> = {}) { this.set(initial); }

  /** Sets the whole address (as Back/Forward or a reload would). */
  set(params: Record<string, string>) { this.current = { ...params }; this.params$.next(convertToParamMap(this.current)); }
  get value(): Record<string, string> { return { ...this.current }; }

  install(router: Router) {
    const spy = jasmine.isSpy(router.navigate) ? (router.navigate as jasmine.Spy) : spyOn(router, 'navigate');
    spy.and.callFake((_commands: any, extras: any = {}) => {
      this.navigations.push({ queryParams: extras.queryParams ?? {}, replaceUrl: !!extras.replaceUrl });
      const next = { ...this.current };
      for (const [k, v] of Object.entries(extras.queryParams ?? {})) {
        if (v === null || v === undefined) delete next[k]; else next[k] = String(v);
      }
      this.set(next);
      return Promise.resolve(true);
    });
  }
}

/** Forget remembered page sizes so tests do not affect each other. */
export function clearRememberedSizes() {
  try { for (const k of ['jobs', 'classes', 'deps']) localStorage.removeItem('listPageSize.' + k); } catch { /* ignore */ }
}
