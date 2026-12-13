import { useCallback, useEffect, useId, useRef, useState } from "react";
import type { FormEvent } from "react";
import { ApiRequestError } from "../../api/request";
import { Dialog } from "../../components/Dialog";
import { Toast } from "../../components/Toast";
import type { ToastMessage } from "../../components/Toast";
import { mediaErrorMessage, requestUpload } from "./api";
import { formatFileSize } from "./mediaFormat";

const extensions = [".jpg", ".jpeg", ".png", ".mp4", ".mp3", ".wav"];
const fileErrorCodes = new Set(["INVALID_MEDIA", "UNSUPPORTED_MEDIA", "MEDIA_TOO_LARGE"]);

export function MediaUploadDialog({ accessToken, onDismiss, onUploaded, onSessionExpired }: {
  accessToken: string;
  onDismiss: () => void;
  onUploaded: () => void;
  onSessionExpired: () => void;
}) {
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<{ message: string; field: boolean } | null>(null);
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const request = useRef<AbortController | null>(null);
  const fileId = useId();
  const dismissToast = useCallback(() => setToast(null), []);

  useEffect(() => () => request.current?.abort(), []);
  useEffect(() => {
    if (!busy && failure?.field) input.current?.focus();
  }, [busy, failure]);

  function showFailure(message: string, field: boolean) {
    setFailure({ message, field });
    setToast({ tone: "error", message });
  }

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (request.current) return;
    if (!file || file.size === 0) {
      showFailure(file ? "Tệp đang rỗng. Hãy chọn tệp khác." : "Hãy chọn một tệp để tải lên.", true);
      return;
    }
    if (!extensions.some((extension) => file.name.toLowerCase().endsWith(extension))) {
      showFailure("Hãy chọn tệp JPEG, PNG, MP4, MP3 hoặc WAV.", true);
      return;
    }

    const controller = new AbortController();
    request.current = controller;
    setFailure(null);
    setBusy(true);
    try {
      await requestUpload(accessToken, file, controller.signal);
      onUploaded();
    } catch (error) {
      if (controller.signal.aborted) return;
      if (error instanceof ApiRequestError && error.status === 401) {
        onSessionExpired();
        return;
      }
      showFailure(mediaErrorMessage(error, "upload"),
        error instanceof ApiRequestError && fileErrorCodes.has(error.code));
    } finally {
      request.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  return (
    <Dialog title="Tải tệp lên" onDismiss={onDismiss} busy={busy}>
      <form className="media-upload-form" onSubmit={(event) => void upload(event)}>
        <div className="media-field">
          <label htmlFor={fileId}>Tệp media</label>
          <input ref={input} id={fileId} type="file" accept={extensions.join(",")} disabled={busy}
            aria-invalid={failure?.field || undefined}
            aria-describedby={`${fileId}-formats${failure?.field ? ` ${fileId}-error` : ""}`}
            onChange={(event) => {
              setFile(event.currentTarget.files?.[0] ?? null);
              setFailure(null);
            }} />
          <p id={`${fileId}-formats`} className="media-hint">JPEG, PNG, MP4, MP3 hoặc WAV</p>
          {file && <p className="media-hint">Dung lượng {formatFileSize(file.size)}</p>}
          {failure && <p id={`${fileId}-error`} className="media-inline-error">{failure.message}</p>}
        </div>
        {busy && <div className="media-upload-progress" role="status">
          <progress aria-label="Đang tải và xử lý tệp" />
          <span>Đang tải và xử lý tệp…</span>
        </div>}
        <footer className="media-dialog-actions">
          <button className="media-button" type="button" onClick={onDismiss} disabled={busy}>Hủy</button>
          <button className="media-button media-button--primary" type="submit" disabled={busy}>Tải lên</button>
        </footer>
      </form>
      <Toast value={toast} onDismiss={dismissToast} />
    </Dialog>
  );
}
