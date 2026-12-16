import { useState } from "react";
import type { FormEvent } from "react";
import { ApiRequestError } from "../../api/request";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { Dialog } from "../../components/Dialog";
import { requestCreateUser } from "./api";
import type { NewUser, UserProfile } from "./api";

const fields = [
  { key: "displayName", label: "Tên hiển thị", type: "text", maxLength: 255 },
  { key: "email", label: "Email", type: "email", maxLength: 254 },
  { key: "password", label: "Mật khẩu", type: "password", maxLength: 72 },
] as const;
type Errors = Partial<Record<keyof NewUser, string>>;

export function CreateUserDialog({ onDismiss, onCreated, ...access }: ActionAccess & {
  onDismiss: () => void;
  onCreated: (user: UserProfile) => void;
}) {
  const [errors, setErrors] = useState<Errors>({});
  const action = useApiAction(access);
  const emailInUse = action.failure?.code === "USER_EMAIL_EXISTS";

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    const values = {
      displayName: String(data.get("displayName") ?? "").trim(),
      email: String(data.get("email") ?? "").trim(),
      password: String(data.get("password") ?? ""),
    };
    const email = form.elements.namedItem("email") as HTMLInputElement;
    const validation = validateNewUser(values, email.validity.typeMismatch);
    setErrors(validation);
    const firstError = fields.find(({ key }) => validation[key]);
    if (firstError) {
      action.clearError();
      (form.elements.namedItem(firstError.key) as HTMLInputElement).focus();
      return;
    }
    void action.run((signal) => requestCreateUser(access.accessToken, values, signal), onCreated, createUserError);
  }

  return <Dialog title="Tạo tài khoản người dùng" busy={action.busy} onDismiss={onDismiss}>
    <form className="sign-in-form" noValidate aria-busy={action.busy} onSubmit={submit}>
      {fields.map(({ key, label, type, maxLength }) => {
        const error = errors[key] ?? (key === "email" && emailInUse ? action.failure?.message : undefined);
        return <div className="identity-field" key={key}>
          <label htmlFor={`new-user-${key}`}>{label}</label>
          <input id={`new-user-${key}`} name={key} type={type} required maxLength={maxLength}
            autoComplete={key === "password" ? "new-password" : "off"} readOnly={action.busy}
            aria-invalid={Boolean(error)} aria-describedby={error ? `new-user-${key}-error` : undefined}
            onChange={() => { setErrors({ ...errors, [key]: undefined }); action.clearError(); }} />
          {error && <p className="identity-field-error" id={`new-user-${key}-error`} role="alert">{error}</p>}
        </div>;
      })}
      {action.failure && !emailInUse && <p className="identity-notice identity-notice--error" role="alert">
        {action.failure.message}</p>}
      <div className="operations-actions">
        <button className="media-button" type="button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
        <button className="media-button media-button--primary" type="submit" disabled={action.busy}>
          {action.busy ? "Đang tạo…" : "Tạo tài khoản"}
        </button>
      </div>
    </form>
  </Dialog>;
}

function validateNewUser(values: NewUser, invalidEmail: boolean): Errors {
  const errors: Errors = {};
  if (values.displayName.length === 0 || values.displayName.length > 255) errors.displayName = "Nhập tên từ 1 đến 255 ký tự.";
  if (values.email.length === 0 || values.email.length > 254 || invalidEmail) errors.email = "Nhập địa chỉ email hợp lệ.";
  if (!values.password.trim()) errors.password = "Nhập mật khẩu.";
  else if (new TextEncoder().encode(values.password).length > 72) errors.password = "Mật khẩu tối đa 72 byte UTF-8.";
  return errors;
}

function createUserError(error: unknown) {
  if (error instanceof ApiRequestError) {
    if (error.code === "USER_EMAIL_EXISTS") return "Email này đã được sử dụng.";
    if (error.code === "NETWORK_ERROR") return "Không kết nối được AdSync. Kiểm tra kết nối rồi thử lại.";
    if (error.status === 403) return "Chỉ quản trị viên có thể tạo tài khoản.";
    if (error.status === 400) return "Thông tin tài khoản chưa hợp lệ. Hãy kiểm tra các trường.";
  }
  return "Không tạo được tài khoản. Hãy thử lại.";
}
