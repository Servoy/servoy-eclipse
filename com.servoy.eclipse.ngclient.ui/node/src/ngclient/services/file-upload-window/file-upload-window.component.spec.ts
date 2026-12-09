import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FileUploadWindowComponent } from './file-upload-window.component';
import { HttpEventType, HttpProgressEvent, provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { I18NProvider } from '../i18n_provider.service';
import { I18NListener } from '@servoy/public';
describe('FileUploadWindowComponent', () => {
  let component: FileUploadWindowComponent;
  let fixture: ComponentFixture<FileUploadWindowComponent>;
  let i18nProvider: any;
  const i18n: I18NListener = { messages: () => i18n, destroy: () => {} };
  beforeEach(async () => {
    i18nProvider = {
      getI18NMessages: vi.fn(),
      listenForI18NMessages: vi.fn(),
    } as any;
    const promise = Promise.resolve({});
    i18nProvider.getI18NMessages.mockReturnValue(promise);
    i18nProvider.listenForI18NMessages.mockReturnValue(i18n);
    await TestBed.configureTestingModule({
      imports: [FileUploadWindowComponent],
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), { provide: I18NProvider, useValue: i18nProvider }],
    }).compileComponents();
  });
  beforeEach(() => {
    fixture = TestBed.createComponent(FileUploadWindowComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });
  it('should create', () => {
    expect(component).toBeTruthy();
  });
  describe('parsedFilter computed signal', () => {
    it('should return the original filter and maxUploadFileSize 0 when no maxUploadFileSize is present', () => {
      component.filter.set('.jpg,.png');
      const result = component.parsedFilter();
      expect(result.acceptFilter).toBe('.jpg,.png');
      expect(result.maxUploadFileSize).toBe(0);
    });
    it('should return acceptFilter without maxUploadFileSize entry and extract the size value', () => {
      component.filter.set('.jpg,.png,maxUploadFileSize=2048');
      const result = component.parsedFilter();
      expect(result.acceptFilter).toBe('.jpg,.png');
      expect(result.maxUploadFileSize).toBe(2048);
    });
    it('should handle filter with only maxUploadFileSize entry', () => {
      component.filter.set('maxUploadFileSize=512');
      const result = component.parsedFilter();
      expect(result.acceptFilter).toBe('');
      expect(result.maxUploadFileSize).toBe(512);
    });
    it('should return maxUploadFileSize 0 and acceptFilter undefined when filter is undefined', () => {
      component.filter.set(undefined);
      const result = component.parsedFilter();
      expect(result.acceptFilter).toBeUndefined();
      expect(result.maxUploadFileSize).toBe(0);
    });
    it('should ignore a non-numeric maxUploadFileSize value', () => {
      component.filter.set('.pdf,maxUploadFileSize=abc');
      const result = component.parsedFilter();
      expect(result.acceptFilter).toBe('.pdf');
      expect(result.maxUploadFileSize).toBe(0);
    });
    it('should recompute when filter signal changes', () => {
      component.filter.set('.jpg,maxUploadFileSize=1024');
      expect(component.parsedFilter().maxUploadFileSize).toBe(1024);
      component.filter.set('.png,maxUploadFileSize=2048');
      expect(component.parsedFilter().maxUploadFileSize).toBe(2048);
      expect(component.parsedFilter().acceptFilter).toBe('.png');
    });
  });
  describe('getAcceptFilter', () => {
    it('should return the cleaned filter without maxUploadFileSize', () => {
      component.filter.set('.jpg,.png,maxUploadFileSize=1000');
      expect(component.getAcceptFilter()).toBe('.jpg,.png');
    });
    it('should return original filter when no maxUploadFileSize is present', () => {
      component.filter.set('.jpg,.png');
      expect(component.getAcceptFilter()).toBe('.jpg,.png');
    });
    it('should not throw when called during template rendering (NG0600 regression)', () => {
      component.filter.set('image/*,maxUploadFileSize=2048');
      expect(() => fixture.detectChanges()).not.toThrow();
    });
  });
  describe('fileChange and oversized file detection', () => {
    const makeFile = (name: string, sizeKB: number): File =>
      new File([new ArrayBuffer(sizeKB * 1024)], name, {
        type: 'application/octet-stream',
      });
    const makeFileChangeEvent = (files: File[]): Event => {
      const fileList: any = Object.create(null);
      files.forEach((f, i) => {
        fileList[String(i)] = f;
      });
      Object.defineProperty(fileList, 'length', {
        value: files.length,
        enumerable: false,
      });
      const input = document.createElement('input');
      input.type = 'file';
      Object.defineProperty(input, 'files', { value: fileList });
      return { target: input } as unknown as Event;
    };
    it('should not mark file as oversized when no maxUploadFileSize is set', () => {
      component.filter.set('.jpg');
      const event = makeFileChangeEvent([makeFile('photo.jpg', 500)]);
      component.fileChange(event);
      expect(component.oversizedFiles.size).toBe(0);
    });
    it('should mark file as oversized when it exceeds maxUploadFileSize', () => {
      component.filter.set('.jpg,maxUploadFileSize=100');
      const event = makeFileChangeEvent([makeFile('big.jpg', 200)]);
      component.fileChange(event);
      expect(component.oversizedFiles.has('big.jpg')).toBe(true);
    });
    it('should not mark file as oversized when it is within maxUploadFileSize', () => {
      component.filter.set('.jpg,maxUploadFileSize=500');
      const event = makeFileChangeEvent([makeFile('small.jpg', 200)]);
      component.fileChange(event);
      expect(component.oversizedFiles.has('small.jpg')).toBe(false);
    });
    it('should still add oversized files to uploadFiles for display', () => {
      component.filter.set('maxUploadFileSize=10');
      const event = makeFileChangeEvent([makeFile('huge.jpg', 500)]);
      component.fileChange(event);
      expect(component.uploadFiles.length).toBe(1);
      expect(component.oversizedFiles.has('huge.jpg')).toBe(true);
    });
  });
  describe('getDisplayName', () => {
    it('should return plain name for valid files', () => {
      component.filter.set('maxUploadFileSize=100');
      const file = new File([], 'valid.jpg');
      expect(component.getDisplayName(file)).toBe('valid.jpg');
    });
    it('should append size info for oversized files', () => {
      component.filter.set('maxUploadFileSize=100');
      component.oversizedFiles.add('big.jpg');
      const file = new File([], 'big.jpg');
      expect(component.getDisplayName(file)).toBe('big.jpg ( > 100 KB )');
    });
  });
  describe('isFileValidForUpload', () => {
    it('should return true for files not in oversizedFiles', () => {
      const file = new File([], 'ok.pdf');
      expect(component.isFileValidForUpload(file)).toBe(true);
    });
    it('should return false for files in oversizedFiles', () => {
      component.oversizedFiles.add('toobig.pdf');
      const file = new File([], 'toobig.pdf');
      expect(component.isFileValidForUpload(file)).toBe(false);
    });
  });
  describe('doUpload progress', () => {
    const uploadUrl = '/resources/upload';
    let httpMock: HttpTestingController;
    const progressBar = (): HTMLElement => fixture.nativeElement.querySelector('.svy-progress-bar');
    const button = (cls: string): HTMLElement => fixture.nativeElement.querySelector('.' + cls);
    const progressEvent = (loaded: number, total?: number): HttpProgressEvent => ({ type: HttpEventType.UploadProgress, loaded, total }) as HttpProgressEvent;
    const startUpload = () => {
      component.url.set(uploadUrl);
      component.uploadFiles.push(new File(['content'], 'a.txt'));
      component.doUpload();
      return httpMock.expectOne(uploadUrl);
    };
    beforeEach(() => {
      httpMock = TestBed.inject(HttpTestingController);
    });
    afterEach(() => {
      vi.useRealTimers();
      httpMock.verify();
    });
    it('should post the selected files as FormData with progress reporting', () => {
      const req = startUpload();
      expect(req.request.method).toBe('POST');
      expect(req.request.reportProgress).toBe(true);
      const body = req.request.body as FormData;
      expect(body instanceof FormData).toBe(true);
      const uploads = body.getAll('uploads[]');
      expect(uploads.length).toBe(1);
      expect((uploads[0] as File).name).toBe('a.txt');
      expect(component.isUploading()).toBe(true);
      expect(component.progress()).toBe(0);
    });
    it('should follow UploadProgress events in progress(), getProgress() and the rendered bar', () => {
      const req = startUpload();
      req.event(progressEvent(25, 100));
      expect(component.progress()).toBe(25);
      expect(component.getProgress('%')).toBe('25%');
      expect(() => fixture.detectChanges()).not.toThrow();
      expect(progressBar().style.width).toBe('25%');
      expect(progressBar().getAttribute('aria-valuenow')).toBe('25');
      req.event(progressEvent(80, 100));
      expect(component.progress()).toBe(80);
      fixture.detectChanges();
      expect(progressBar().style.width).toBe('80%');
      expect(progressBar().getAttribute('aria-valuenow')).toBe('80');
    });
    it('should compute the percentage from loaded and total', () => {
      const req = startUpload();
      req.event(progressEvent(512, 2048));
      expect(component.progress()).toBe(25);
    });
    it('should never move the progress backwards', () => {
      const req = startUpload();
      req.event(progressEvent(80, 100));
      req.event(progressEvent(50, 100));
      expect(component.progress()).toBe(80);
      fixture.detectChanges();
      expect(progressBar().style.width).toBe('80%');
    });
    it('should ignore progress events without a total', () => {
      const req = startUpload();
      req.event(progressEvent(25, 100));
      req.event(progressEvent(60));
      expect(component.progress()).toBe(25);
      fixture.detectChanges();
      expect(progressBar().style.width).toBe('25%');
    });
    it('should ignore progress events with a zero total', () => {
      const req = startUpload();
      req.event(progressEvent(10, 0));
      expect(component.progress()).toBe(0);
      expect(component.getProgress('%')).toBe('');
      req.event(progressEvent(25, 100));
      req.event(progressEvent(10, 0));
      expect(component.progress()).toBe(25);
    });
    it('should disable cancel and upload buttons while uploading', () => {
      startUpload();
      fixture.detectChanges();
      expect(button('svy-upload-btn-cancel').hasAttribute('disabled')).toBe(true);
      expect(button('svy-upload-btn-upload').hasAttribute('disabled')).toBe(true);
    });
    it('should not close while the upload is running', () => {
      const closed = vi.fn();
      component.setOnCloseCallback(closed);
      startUpload();
      component.dismiss();
      expect(closed).not.toHaveBeenCalled();
    });
    it('should close the dialog 2 seconds after the response', () => {
      vi.useFakeTimers();
      const closed = vi.fn();
      component.setOnCloseCallback(closed);
      const req = startUpload();
      req.flush({});
      vi.advanceTimersByTime(1999);
      expect(component.isUploading()).toBe(true);
      expect(closed).not.toHaveBeenCalled();
      vi.advanceTimersByTime(1);
      expect(component.isUploading()).toBe(false);
      expect(closed).toHaveBeenCalledTimes(1);
    });
    it('should show the error, stop uploading and allow dismissing after a failed upload', () => {
      const closed = vi.fn();
      component.setOnCloseCallback(closed);
      const req = startUpload();
      req.flush('boom', { status: 500, statusText: 'Server Error' });
      expect(component.errorText()).toContain('500');
      expect(component.isUploading()).toBe(false);
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.svy-progress strong').textContent).toBe(component.errorText());
      expect(button('svy-upload-btn-cancel').hasAttribute('disabled')).toBe(false);
      component.dismiss();
      expect(closed).toHaveBeenCalledTimes(1);
    });
    it('should reset progress and error text when uploading again after a failure', () => {
      const first = startUpload();
      first.event(progressEvent(60, 100));
      first.flush('boom', { status: 500, statusText: 'Server Error' });
      expect(component.errorText()).not.toBe('');
      component.doUpload();
      const second = httpMock.expectOne(uploadUrl);
      expect(component.progress()).toBe(0);
      expect(component.errorText()).toBe('');
      expect(component.isUploading()).toBe(true);
      second.event(progressEvent(10, 100));
      expect(component.progress()).toBe(10);
    });
    it('should not send a request when only oversized files are selected', () => {
      component.url.set(uploadUrl);
      component.uploadFiles.push(new File(['content'], 'big.jpg'));
      component.oversizedFiles.add('big.jpg');
      component.doUpload();
      httpMock.expectNone(uploadUrl);
      expect(component.isUploading()).toBe(false);
    });
  });
});
