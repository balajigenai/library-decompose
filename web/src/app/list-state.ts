/** Shared helpers for URL-backed list paging. In the address, `page` is 1-based and omitted for the first page; `size` is omitted for the default. */
export const PAGE_SIZES = [20, 50, 100];
export const DEFAULT_PAGE_SIZE = 20;

/** Reads a 1-based `page` address value as a zero-based index; anything invalid is the first page. */
export function readPage(value: string | null): number {
  const n = Number(value);
  return value !== null && Number.isInteger(n) && n >= 1 ? n - 1 : 0;
}

/** Reads a `size` address value; unsupported values fall back to the default. */
export function readSize(value: string | null): number {
  const n = Number(value);
  return PAGE_SIZES.includes(n) ? n : DEFAULT_PAGE_SIZE;
}

export function pageParam(page: number): string | null { return page > 0 ? String(page + 1) : null; }
export function sizeParam(size: number): string | null { return size !== DEFAULT_PAGE_SIZE ? String(size) : null; }

export function pageCount(total: number, size: number): number { return size > 0 ? Math.ceil(total / size) : 0; }
export function lastValidPage(total: number, size: number): number { return Math.max(0, pageCount(total, size) - 1); }

export type ListKey = 'jobs' | 'classes' | 'deps';
const STORAGE_PREFIX = 'listPageSize.';

/** The size remembered for a list, or null when none is stored, it is unsupported, or storage is unavailable. */
export function storedSize(list: ListKey): number | null {
  try {
    const n = Number(localStorage.getItem(STORAGE_PREFIX + list));
    return PAGE_SIZES.includes(n) ? n : null;
  } catch { return null; }
}

/** Remembers the size chosen for a list; silently does nothing when storage is unavailable. */
export function rememberSize(list: ListKey, size: number): void {
  try { localStorage.setItem(STORAGE_PREFIX + list, String(size)); } catch { /* storage blocked: keep the default behaviour */ }
}

/** Effective size: a supported value in the address, else the remembered size, else the default. */
export function resolveSize(value: string | null, list: ListKey): number {
  const n = Number(value);
  if (value !== null && PAGE_SIZES.includes(n)) return n;
  return storedSize(list) ?? DEFAULT_PAGE_SIZE;
}
