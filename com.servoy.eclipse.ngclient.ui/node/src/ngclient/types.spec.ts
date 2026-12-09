import { ComponentCache, FormCache, PartCache } from './types';

describe('FormCache.getBodyPartLayout (SVY-21655)', () => {
    const bodyLayout = { position: 'absolute', 'overflow-x': 'hidden', 'overflow-y': 'hidden' };
    const otherLayout = { position: 'absolute', overflow: 'hidden' };

    function createFormCache(): FormCache {
        return new FormCache('testform', { width: 640, height: 490 }, false, '', null);
    }

    it('should return the layout of the body part when it is the only part', () => {
        const formCache = createFormCache();
        formCache.addPart(new PartCache('body', ['svy-body'], bodyLayout));

        expect(formCache.getBodyPartLayout()).toEqual(bodyLayout);
    });

    it('should return the layout of the body part when header parts come before it', () => {
        const formCache = createFormCache();
        formCache.addPart(new PartCache('titleheader', ['svy-titleheader'], otherLayout));
        formCache.addPart(new PartCache('header', ['svy-header'], otherLayout));
        formCache.addPart(new PartCache('body', ['svy-body'], bodyLayout));
        formCache.addPart(new PartCache('footer', ['svy-footer'], otherLayout));

        expect(formCache.getBodyPartLayout()).toEqual(bodyLayout);
    });

    describe('without a body part', () => {
        const NEVER_NEVER = 32 + 4; // HORIZONTAL_SCROLLBAR_NEVER + VERTICAL_SCROLLBAR_NEVER

        // the form's own properties are the model of the unnamed ('') component
        function addFormModel(formCache: FormCache, model: { [property: string]: unknown }) {
            formCache.add(new ComponentCache('', 'form', undefined, [], undefined, null).initForDesigner(model));
        }

        it('should derive the layout from the form scrollbars when the form only has a footer part', () => {
            const formCache = createFormCache();
            addFormModel(formCache, { scrollbars: NEVER_NEVER });
            formCache.addPart(new PartCache('footer', ['svy-footer'], otherLayout));

            expect(formCache.getBodyPartLayout()).toEqual({ 'overflow-x': 'hidden', 'overflow-y': 'hidden' });
        });

        it('should derive auto overflow from default form scrollbars', () => {
            const formCache = createFormCache();
            addFormModel(formCache, { scrollbars: 0 });
            formCache.addPart(new PartCache('footer', ['svy-footer'], otherLayout));

            expect(formCache.getBodyPartLayout()).toEqual({ 'overflow-x': 'auto', 'overflow-y': 'auto' });
        });

        it('should prefer the body part layout over the form scrollbars', () => {
            const formCache = createFormCache();
            addFormModel(formCache, { scrollbars: 0 });
            formCache.addPart(new PartCache('body', ['svy-body'], bodyLayout));

            expect(formCache.getBodyPartLayout()).toEqual(bodyLayout);
        });

        it('should return undefined when the form model has no scrollbars', () => {
            const formCache = createFormCache();
            addFormModel(formCache, {});
            formCache.addPart(new PartCache('footer', ['svy-footer'], otherLayout));

            expect(formCache.getBodyPartLayout()).toBeUndefined();
        });

        it('should return undefined for a responsive form', () => {
            const formCache = new FormCache('testform', { width: 640, height: 490 }, true, '', null);
            addFormModel(formCache, { scrollbars: NEVER_NEVER });

            expect(formCache.getBodyPartLayout()).toBeUndefined();
        });
    });
});
