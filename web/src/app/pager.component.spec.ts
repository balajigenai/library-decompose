import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PagerComponent } from './pager.component';

describe('PagerComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [PagerComponent] }).compileComponents();
  });

  function createPager(page: number, totalPages: number, total: number, size = 50): ComponentFixture<PagerComponent> {
    const fixture = TestBed.createComponent(PagerComponent);
    fixture.componentRef.setInput('page', page);
    fixture.componentRef.setInput('totalPages', totalPages);
    fixture.componentRef.setInput('total', total);
    fixture.componentRef.setInput('size', size);
    fixture.detectChanges();
    return fixture;
  }

  function pageButtons(fixture: ComponentFixture<PagerComponent>): HTMLButtonElement[] {
    return Array.from(fixture.nativeElement.querySelectorAll('.navigation button[aria-label^="Page "]'));
  }

  it('shows the item range and supported page sizes', () => {
    const fixture = createPager(2, 5, 230);
    const element: HTMLElement = fixture.nativeElement;

    expect(element.querySelector('.range')?.textContent?.trim()).toBe('101–150 of 230');
    expect(Array.from(element.querySelectorAll('select option')).map(option => option.textContent?.trim())).toEqual(['20', '50', '100']);
  });

  it('shows the active page size in the rows-per-page selector', () => {
    for (const size of [20, 50, 100]) {
      const fixture = createPager(0, 1, 10, size);
      const select: HTMLSelectElement = fixture.nativeElement.querySelector('select');

      expect(select.value).toBe(String(size));
      expect(select.options[select.selectedIndex].textContent?.trim()).toBe(String(size));
      fixture.destroy();
    }
  });

  it('keeps the selector in step when the active size changes', () => {
    const fixture = createPager(0, 1, 10, 50);
    fixture.componentRef.setInput('size', 100);
    fixture.detectChanges();

    expect((fixture.nativeElement.querySelector('select') as HTMLSelectElement).value).toBe('100');
    fixture.destroy();
  });

  it('shows every page number when there are at most seven pages', () => {
    for (let totalPages = 2; totalPages <= 7; totalPages++) {
      const fixture = createPager(0, totalPages, totalPages * 50);
      expect(pageButtons(fixture).map(button => button.textContent?.trim())).toEqual(
        Array.from({ length: totalPages }, (_, index) => String(index + 1))
      );
      expect(fixture.nativeElement.querySelector('.ellipsis')).toBeNull();
      fixture.destroy();
    }
  });

  it('uses first and last pages with ellipses for larger page counts', () => {
    const fixture = createPager(5, 12, 600);

    expect(pageButtons(fixture).map(button => button.textContent?.trim())).toEqual(['1', '5', '6', '7', '12']);
    expect(fixture.nativeElement.querySelectorAll('.ellipsis').length).toBe(2);
  });

  it('omits navigation for zero or one page and shows the empty range', () => {
    const empty = createPager(0, 0, 0);
    expect(empty.nativeElement.querySelector('.range')?.textContent?.trim()).toBe('0 of 0');
    expect(empty.nativeElement.querySelector('.navigation')).toBeNull();
    expect(pageButtons(empty).length).toBe(0);

    const single = createPager(0, 1, 49);
    expect(single.nativeElement.querySelector('.navigation')).toBeNull();
    expect(pageButtons(single).length).toBe(0);
  });

  it('disables boundary controls and emits page selections', () => {
    const fixture = createPager(0, 4, 180);
    const component = fixture.componentInstance;
    const selectedPages: number[] = [];
    component.pageChange.subscribe(page => selectedPages.push(page));

    expect(fixture.nativeElement.querySelector('[aria-label="First page"]').disabled).toBeTrue();
    expect(fixture.nativeElement.querySelector('[aria-label="Previous page"]').disabled).toBeTrue();
    expect(fixture.nativeElement.querySelector('[aria-label="Next page"]').disabled).toBeFalse();
    expect(fixture.nativeElement.querySelector('[aria-label="Last page"]').disabled).toBeFalse();
    fixture.nativeElement.querySelector('[aria-label="Next page"]').click();
    fixture.nativeElement.querySelector('[aria-label="Last page"]').click();
    expect(selectedPages).toEqual([1, 3]);

    fixture.componentRef.setInput('page', 3);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[aria-label="First page"]').disabled).toBeFalse();
    expect(fixture.nativeElement.querySelector('[aria-label="Previous page"]').disabled).toBeFalse();
    expect(fixture.nativeElement.querySelector('[aria-label="Next page"]').disabled).toBeTrue();
    expect(fixture.nativeElement.querySelector('[aria-label="Last page"]').disabled).toBeTrue();
    fixture.nativeElement.querySelector('[aria-label="First page"]').click();
    expect(selectedPages).toEqual([1, 3, 0]);
  });

  it('marks the current page and keeps navigation and page-size controls keyboard focusable', () => {
    const fixture = createPager(1, 3, 120);
    const currentPage = fixture.nativeElement.querySelector('[aria-current="page"]') as HTMLButtonElement;
    const nextPage = fixture.nativeElement.querySelector('[aria-label="Next page"]') as HTMLButtonElement;
    const pageSize = fixture.nativeElement.querySelector('select') as HTMLSelectElement;

    expect(currentPage.textContent?.trim()).toBe('2');
    expect(currentPage.tabIndex).toBe(0);
    nextPage.focus();
    expect(document.activeElement).toBe(nextPage);
    pageSize.focus();
    expect(document.activeElement).toBe(pageSize);
  });

  it('shows the correct range on an empty and partial final page', () => {
    const empty = createPager(0, 0, 0);
    expect(empty.nativeElement.querySelector('.range')?.textContent?.trim()).toBe('0 of 0');

    const partial = createPager(4, 5, 230);
    expect(partial.nativeElement.querySelector('.range')?.textContent?.trim()).toBe('201–230 of 230');
  });

  describe('go to page', () => {
    function jumpTo(fixture: ComponentFixture<PagerComponent>, value: string) {
      const input = fixture.nativeElement.querySelector('.jump input') as HTMLInputElement;
      input.value = value;
      (fixture.nativeElement.querySelector('.jump') as HTMLFormElement).dispatchEvent(new Event('submit', { cancelable: true }));
    }

    it('is shown only for eight or more pages', () => {
      expect(createPager(0, 7, 140, 20).nativeElement.querySelector('.jump')).toBeNull();
      expect(createPager(0, 8, 160, 20).nativeElement.querySelector('.jump')).not.toBeNull();
    });

    it('has an accessible label', () => {
      const fixture = createPager(0, 20, 400, 20);
      expect(fixture.nativeElement.querySelector('.jump label')?.textContent).toContain('Go to page');
      expect(fixture.nativeElement.querySelector('.jump input').getAttribute('aria-label')).toBe('Go to page, 1 to 20');
    });

    it('emits the zero-based page for a valid entry', () => {
      const fixture = createPager(0, 20, 400, 20);
      const emitted: number[] = [];
      fixture.componentInstance.pageChange.subscribe(p => emitted.push(p));
      jumpTo(fixture, '12');
      expect(emitted).toEqual([11]);
    });

    it('clamps out-of-range entries to the first or last page', () => {
      const fixture = createPager(5, 20, 400, 20);
      const emitted: number[] = [];
      fixture.componentInstance.pageChange.subscribe(p => emitted.push(p));
      jumpTo(fixture, '0');
      jumpTo(fixture, '99');
      expect(emitted).toEqual([0, 19]);
    });

    it('ignores empty, non-integer and unchanged entries', () => {
      const fixture = createPager(4, 20, 400, 20);
      const emitted: number[] = [];
      fixture.componentInstance.pageChange.subscribe(p => emitted.push(p));
      for (const v of ['', '  ', '2.5', 'abc', '5']) jumpTo(fixture, v);
      expect(emitted).toEqual([]);
    });
  });
});
