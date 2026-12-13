import { useState } from "react";
import type { FormEvent } from "react";
import { IdentityRequestError } from "./api";
import type { LoginCredentials, LoginField } from "./api";

type FieldErrors = Partial<Record<LoginField, string>>;

interface SignInFormProps {
  notice?: string;
  onSignIn: (credentials: LoginCredentials, remember: boolean) => Promise<void>;
  onError: (message: string) => void;
}

export function SignInForm({ notice, onSignIn, onError }: SignInFormProps) {
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [formError, setFormError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  function clearError(field: LoginField) {
    setFieldErrors((current) => ({ ...current, [field]: undefined }));
    setFormError("");
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    // Kiểm tra dữ liệu theo hợp đồng API trước khi gửi thông tin đăng nhập.
    const form = event.currentTarget;
    const email = form.elements.namedItem("email") as HTMLInputElement;
    const data = new FormData(form);
    const credentials = { email: email.value.trim(), password: String(data.get("password") ?? "") };
    const errors = validateCredentials(credentials, email.validity.typeMismatch);
    setFormError("");
    setFieldErrors(errors);
    if (errors.email || errors.password) {
      const field = errors.email ? "email" : "password";
      (form.elements.namedItem(field) as HTMLInputElement).focus();
      onError("Kiểm tra các trường được đánh dấu.");
      return;
    }

    setSubmitting(true);
    try {
      await onSignIn(credentials, data.has("remember"));
    } catch (error) {
      const failure = describeFailure(error);
      setFieldErrors(failure.fields);
      setFormError(failure.message);
      onError(failure.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form className="sign-in-form" onSubmit={handleSubmit} noValidate aria-busy={submitting}>
      {notice && !formError && <p className="identity-notice">{notice}</p>}
      <div className="identity-field">
        <label htmlFor="sign-in-email">Email</label>
        <input
          id="sign-in-email" name="email" type="email" autoComplete="username" required
          autoCapitalize="none" spellCheck={false} placeholder="ten@congty.vn" readOnly={submitting}
          aria-invalid={Boolean(fieldErrors.email)} aria-describedby={fieldErrors.email ? "email-error" : undefined}
          onChange={() => clearError("email")}
        />
        {fieldErrors.email && <p className="identity-field-error" id="email-error">{fieldErrors.email}</p>}
      </div>
      <PasswordField error={fieldErrors.password} readOnly={submitting} onChange={() => clearError("password")} />
      <label className="remember-session">
        <input type="checkbox" name="remember" defaultChecked disabled={submitting} />
        Giữ đăng nhập khi tải lại tab này
      </label>
      {formError && <p className="identity-notice identity-notice--error">{formError}</p>}
      <button className="identity-button identity-button--primary" type="submit" disabled={submitting}>
        {submitting ? "Đang đăng nhập…" : "Đăng nhập"}
      </button>
    </form>
  );
}

function PasswordField({ error, readOnly, onChange }: { error?: string; readOnly: boolean; onChange: () => void }) {
  const [revealed, setRevealed] = useState(false);
  return (
    <div className="identity-field">
      <label htmlFor="sign-in-password">Mật khẩu</label>
      <div className="password-control">
        <input
          id="sign-in-password" name="password" type={revealed ? "text" : "password"}
          autoComplete="current-password" required readOnly={readOnly}
          aria-invalid={Boolean(error)} aria-describedby={error ? "password-error" : undefined}
          onChange={onChange}
        />
        <button
          className="password-toggle" type="button" aria-controls="sign-in-password"
          aria-label={revealed ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
          onClick={() => setRevealed((current) => !current)}
        >
          <span className={`password-eye${revealed ? " password-eye--visible" : ""}`} aria-hidden="true" />
        </button>
      </div>
      {error && <p className="identity-field-error" id="password-error">{error}</p>}
    </div>
  );
}

function validateCredentials({ email, password }: LoginCredentials, invalidEmailFormat: boolean): FieldErrors {
  const errors: FieldErrors = {};
  if (!email) errors.email = "Nhập email của bạn.";
  else if (invalidEmailFormat || email.length > 254) errors.email = "Nhập địa chỉ email hợp lệ.";

  if (!password.trim()) errors.password = "Nhập mật khẩu của bạn.";
  else if (new TextEncoder().encode(password).length > 72) errors.password = "Mật khẩu dài tối đa 72 byte.";
  return errors;
}

function describeFailure(error: unknown): { message: string; fields: FieldErrors } {
  const fields: FieldErrors = {};
  if (error instanceof IdentityRequestError) {
    if (error.operation === "profile") {
      return { message: "Không thể tải hồ sơ tài khoản. Vui lòng thử đăng nhập lại.", fields };
    }
    if (error.status === 401) {
      return { message: "Đăng nhập thất bại. Kiểm tra email và mật khẩu.", fields };
    }
    if (error.code === "VALIDATION_ERROR") {
      if (error.fields.includes("email")) fields.email = "Kiểm tra lại địa chỉ email.";
      if (error.fields.includes("password")) fields.password = "Kiểm tra lại mật khẩu.";
      return { message: "Kiểm tra lại thông tin đăng nhập.", fields };
    }
  }
  return { message: "Không thể đăng nhập. Kiểm tra kết nối với máy chủ rồi thử lại.", fields };
}
