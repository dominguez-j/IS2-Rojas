import type {ServerIconImage} from '../model/ServerIconModel';
import type {ServerIconRepository} from '../model/ServerIconRepository';
import {uploadServerIcon} from '../model/uploadServerIcon';
import {waitForServerIconApproval} from '../model/waitForServerIconApproval';

jest.mock('../model/waitForServerIconApproval');

const waitForApproval = jest.mocked(waitForServerIconApproval);
const image: ServerIconImage = {
  mimeType: 'image/png',
  blob: new Blob(['icon']),
  crop: {width: 100, height: 100, centerX: 5000, centerY: 5000, radius: 10000},
};

function makeRepository(): ServerIconRepository {
  return {
    uploadIcon: jest.fn().mockResolvedValue('upload-1'),
    listIcons: jest.fn(),
    getIcon: jest.fn(),
    getUploadState: jest.fn(),
    updateCrop: jest.fn(),
    removeIcon: jest.fn(),
  };
}

afterEach(() => waitForApproval.mockReset());

it('informa el ID del intento aprobado fuera de la espera inicial', async () => {
  waitForApproval
    .mockResolvedValueOnce({status: 'pending'})
    .mockResolvedValueOnce({status: 'approved'});
  const onApproved = jest.fn();
  const onBackgroundFailure = jest.fn();

  await expect(
    uploadServerIcon(
      makeRepository(),
      'server-1',
      image,
      onApproved,
      onBackgroundFailure,
    ),
  ).resolves.toEqual({status: 'pending'});

  expect(onApproved).toHaveBeenCalledWith('upload-1');
  expect(onBackgroundFailure).not.toHaveBeenCalled();
});

it.each(['rejected', 'error'] as const)(
  'avisa que debe retirarse la vista previa tras un resultado tardio: %s',
  async outcome => {
    waitForApproval.mockResolvedValueOnce({status: 'pending'});
    if (outcome === 'rejected') {
      waitForApproval.mockResolvedValueOnce({status: 'rejected', reason: null});
    } else {
      waitForApproval.mockRejectedValueOnce(new Error('network error'));
    }
    const onApproved = jest.fn();
    const onBackgroundFailure = jest.fn();

    await expect(
      uploadServerIcon(
        makeRepository(),
        'server-1',
        image,
        onApproved,
        onBackgroundFailure,
      ),
    ).resolves.toEqual({status: 'pending'});

    expect(onApproved).not.toHaveBeenCalled();
    const message = outcome === 'rejected' ? /rechazada/ : /confirmar/;
    expect(onBackgroundFailure).toHaveBeenCalledWith(
      expect.stringMatching(message),
    );
  },
);
