import { TestBed } from '@angular/core/testing';
import { DOCUMENT } from '@angular/core';
import { TooltipService } from './tooltip.service';
import { WindowRefService } from '../services/windowref.service';

describe('TooltipService html sanitizing', () => {
    let service: TooltipService;
    let doc: Document;

    function removeTooltipDivs() {
        document.querySelectorAll('#mktipmsg').forEach(el => el.remove());
    }

    beforeEach(() => {
        // other tooltip specs can leave their tooltip div (same id) in the document
        removeTooltipDivs();
        TestBed.configureTestingModule({
            providers: [TooltipService, WindowRefService]
        });
        service = TestBed.inject(TooltipService);
        doc = TestBed.inject(DOCUMENT);
    });

    afterEach(() => {
        service.hideTooltip();
        removeTooltipDivs();
    });

    function show(message: string): HTMLElement {
        service.showTooltip({ target: doc.body } as unknown as MouseEvent, message, 1000, 1000);
        return doc.getElementById('mktipmsg');
    }

    it('should remove script tags', () => {
        const tip = show('<b>hi</b><script>window.tooltipXss = true;</script>');
        expect(tip.querySelector('script')).toBeNull();
        expect(tip.querySelector('b').textContent).toBe('hi');
    });

    it('should remove event handler attributes', () => {
        const tip = show('<img src="x" onerror="window.tooltipXss = true"><span onmouseover="window.tooltipXss = true">a</span>');
        expect(tip.querySelector('img').hasAttribute('onerror')).toBeFalse();
        expect(tip.querySelector('span').hasAttribute('onmouseover')).toBeFalse();
    });

    it('should remove javascript: urls', () => {
        const tip = show('<a href="javascript:window.tooltipXss = true">link</a>');
        const href = tip.querySelector('a').getAttribute('href');
        expect(href === null || !href.toLowerCase().startsWith('javascript:')).toBeTrue();
    });

    it('should keep styling', () => {
        const tip = show('<div class="my-class" style="color: red; font-weight: bold">styled</div>');
        const div = tip.querySelector('div');
        expect(div.className).toBe('my-class');
        expect(div.style.color).toBe('red');
        expect(div.style.fontWeight).toBe('bold');
    });

    it('should handle undefined message', () => {
        const tip = show(undefined);
        expect(tip.innerHTML).toBe('');
    });
});
