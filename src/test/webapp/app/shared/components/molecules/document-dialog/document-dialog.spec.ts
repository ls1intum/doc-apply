import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { of } from 'rxjs';
import { DocumentInformationHolderDTO } from 'app/generated/model/document-information-holder-dto';
import { DocumentDialog } from 'app/shared/components/molecules/document-dialog/document-dialog';
import { DocumentHolder } from 'app/shared/models/document-holder';
import { provideTranslateMock } from '../../../../../util/translate.mock';
import { DocumentResourceApi } from 'app/generated/api/document-resource-api';

function createDocument(id: string, name: string, size = 123): DocumentInformationHolderDTO {
  return { id, name, size };
}

function createHolder(id: string, name: string, size = 123): DocumentHolder {
  return { label: `Label ${id}`, document: createDocument(id, name, size) };
}

describe('DocumentDialog', () => {
  let fixture: ComponentFixture<DocumentDialog>;
  let component: DocumentDialog;

  function setHolders(holders: DocumentHolder[], selectedId?: string) {
    fixture.componentRef.setInput('documentHolders', holders);
    if (selectedId !== undefined) {
      component.selectedId.set(selectedId);
    }
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DocumentDialog],
      providers: [
        provideTranslateMock(),
        {
          provide: DocumentResourceApi,
          useValue: { downloadDocument: () => of(new ArrayBuffer(0)) },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(DocumentDialog);
    component = fixture.componentInstance;
  });

  it.each([
    { desc: 'nothing when there are no documents', holders: [], selected: undefined, expected: undefined },
    {
      desc: 'the first document when nothing is selected',
      holders: [createHolder('doc1', 'Doc 1'), createHolder('doc2', 'Doc 2')],
      selected: undefined,
      expected: 'doc1',
    },
    {
      desc: 'the selected document when it is in the list',
      holders: [createHolder('doc1', 'Doc 1'), createHolder('doc2', 'Doc 2')],
      selected: 'doc2',
      expected: 'doc2',
    },
    {
      desc: 'the first document when the selected one is not in the list',
      holders: [createHolder('doc1', 'Doc 1')],
      selected: 'missing',
      expected: 'doc1',
    },
  ])('should select $desc', ({ holders, selected, expected }) => {
    setHolders(holders, selected);

    expect(component.selectedId()).toBe(expected);
    expect(component.selectedDocument()?.id).toBe(expected);
  });
});
