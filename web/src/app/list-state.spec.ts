import { lastValidPage, pageCount, pageParam, readPage, readSize, rememberSize, resolveSize, sizeParam, storedSize } from './list-state';
import { clearRememberedSizes } from './list-test-helpers';

describe('list-state', () => {
  beforeEach(clearRememberedSizes);
  afterEach(clearRememberedSizes);

  it('reads 1-based pages as zero-based and ignores invalid values', () => {
    expect(readPage('3')).toBe(2);
    for (const bad of [null, '', '0', '-2', 'x', '1.5']) expect(readPage(bad)).toBe(0);
  });

  it('accepts only supported sizes', () => {
    expect(readSize('50')).toBe(50);
    for (const bad of [null, '', '30', 'x']) expect(readSize(bad)).toBe(20);
  });

  it('omits default values from the address', () => {
    expect(pageParam(0)).toBeNull();
    expect(pageParam(2)).toBe('3');
    expect(sizeParam(20)).toBeNull();
    expect(sizeParam(100)).toBe('100');
  });

  it('derives page counts and the last valid page', () => {
    expect(pageCount(0, 20)).toBe(0);
    expect(pageCount(41, 20)).toBe(3);
    expect(lastValidPage(0, 20)).toBe(0);
    expect(lastValidPage(41, 20)).toBe(2);
  });

  describe('remembered page size', () => {
    it('uses the address first, then the remembered size, then 20', () => {
      expect(resolveSize(null, 'classes')).toBe(20);
      rememberSize('classes', 50);
      expect(resolveSize(null, 'classes')).toBe(50);
      expect(resolveSize('100', 'classes')).toBe(100);
      expect(resolveSize('33', 'classes')).toBe(50);
    });

    it('keeps each list independent', () => {
      rememberSize('jobs', 100);
      expect(resolveSize(null, 'jobs')).toBe(100);
      expect(resolveSize(null, 'classes')).toBe(20);
      expect(resolveSize(null, 'deps')).toBe(20);
    });

    it('remembers the default size as a choice', () => {
      rememberSize('deps', 50);
      rememberSize('deps', 20);
      expect(storedSize('deps')).toBe(20);
      expect(resolveSize(null, 'deps')).toBe(20);
    });

    it('ignores unsupported stored values', () => {
      localStorage.setItem('listPageSize.jobs', '7');
      expect(storedSize('jobs')).toBeNull();
      expect(resolveSize(null, 'jobs')).toBe(20);
    });

    it('falls back to the default when storage is unavailable', () => {
      spyOn(Storage.prototype, 'getItem').and.throwError('blocked');
      spyOn(Storage.prototype, 'setItem').and.throwError('blocked');
      expect(() => rememberSize('jobs', 50)).not.toThrow();
      expect(resolveSize(null, 'jobs')).toBe(20);
    });
  });
});
