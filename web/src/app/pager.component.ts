import { Component, EventEmitter, Input, Output } from '@angular/core';

type PageItem = number | 'ellipsis';

@Component({
  selector: 'app-pager',
  standalone: true,
  template: `
    <nav class="pager" aria-label="Pagination">
      <span class="range">{{ rangeText }}</span>
      <label class="page-size">Rows per page
        <select aria-label="Rows per page" (change)="changeSize($event)">
          @for (option of pageSizes; track option) {
            <option [value]="option" [selected]="option === size">{{ option }}</option>
          }
        </select>
      </label>
      @if (totalPages > 1) {
        <div class="navigation">
          <button type="button" aria-label="First page" [disabled]="page <= 0" (click)="selectPage(0)">First</button>
          <button type="button" aria-label="Previous page" [disabled]="page <= 0" (click)="selectPage(page - 1)">Previous</button>
          @for (item of pageItems; track $index) {
            @if (item === 'ellipsis') {
              <span class="ellipsis" aria-hidden="true">…</span>
            } @else {
              <button type="button" [attr.aria-label]="'Page ' + (item + 1)"
                [attr.aria-current]="item === page ? 'page' : null" (click)="selectPage(item)">{{ item + 1 }}</button>
            }
          }
          <button type="button" aria-label="Next page" [disabled]="page >= totalPages - 1" (click)="selectPage(page + 1)">Next</button>
          <button type="button" aria-label="Last page" [disabled]="page >= totalPages - 1" (click)="selectPage(totalPages - 1)">Last</button>
        </div>
      }
      @if (totalPages >= 8) {
        <form class="jump" (submit)="jump($event, jumpInput.value)">
          <label>Go to page
            <input #jumpInput type="number" inputmode="numeric" min="1" [max]="totalPages" step="1" [attr.aria-label]="'Go to page, 1 to ' + totalPages" />
          </label>
          <button type="submit">Go</button>
        </form>
      }
    </nav>
  `,
  styles: [`
    :host { display: block; }
    .pager { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; margin: 10px 0; }
    .range { color: var(--muted); }
    .page-size { display: flex; flex-direction: row; align-items: center; gap: 6px; }
    .navigation { display: flex; flex-wrap: wrap; align-items: center; gap: 4px; }
    .navigation button { padding: 5px 9px; }
    .navigation button[aria-current="page"] { border-color: var(--accent); color: var(--accent); font-weight: 700; }
    .jump { display: flex; align-items: center; gap: 6px; }
    .jump label { display: flex; flex-direction: row; align-items: center; gap: 6px; }
    .jump input { width: 5.5em; }
    .ellipsis { padding: 0 3px; color: var(--muted); }
  `]
})
export class PagerComponent {
  @Input() page = 0;
  @Input() size = 20;
  @Input() total = 0;
  @Input() totalPages = 0;
  @Output() pageChange = new EventEmitter<number>();
  @Output() sizeChange = new EventEmitter<number>();

  readonly pageSizes = [20, 50, 100];

  get firstItem(): number {
    return this.total === 0 ? 0 : this.page * this.size + 1;
  }

  get lastItem(): number {
    return Math.min((this.page + 1) * this.size, this.total);
  }

  get rangeText(): string {
    return this.total === 0 ? '0 of 0' : `${this.firstItem}–${this.lastItem} of ${this.total}`;
  }

  get pageItems(): PageItem[] {
    if (this.totalPages <= 7) return Array.from({ length: Math.max(0, this.totalPages) }, (_, index) => index);

    const currentPage = Math.min(Math.max(this.page, 0), this.totalPages - 1);
    const visiblePages = new Set<number>([0, this.totalPages - 1]);
    for (let index = Math.max(1, currentPage - 1); index <= Math.min(this.totalPages - 2, currentPage + 1); index++) {
      visiblePages.add(index);
    }

    const pages = [...visiblePages].sort((a, b) => a - b);
    const items: PageItem[] = [];
    pages.forEach((current, index) => {
      if (index > 0 && current - pages[index - 1] > 1) items.push('ellipsis');
      items.push(current);
    });
    return items;
  }

  selectPage(page: number): void {
    if (Number.isInteger(page) && page >= 0 && page < this.totalPages) this.pageChange.emit(page);
  }

  /** Direct page entry (1-based): clamps to the valid range and ignores empty, non-integer or unchanged input. */
  jump(event: Event, raw: string): void {
    event.preventDefault();
    const n = Number(raw);
    if (raw.trim() === '' || !Number.isInteger(n) || this.totalPages < 1) return;
    const target = Math.min(Math.max(n, 1), this.totalPages) - 1;
    if (target !== this.page) this.pageChange.emit(target);
  }

  changeSize(event: Event): void {
    const size = Number((event.target as HTMLSelectElement).value);
    if (this.pageSizes.includes(size)) this.sizeChange.emit(size);
  }
}
