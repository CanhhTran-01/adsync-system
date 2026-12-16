import { useState } from "react";
import type { ActionAccess } from "../../api/useApiAction";
import type { UserProfile } from "./api";
import { CreateUserDialog } from "./CreateUserDialog";

export function AccountView({ profile, onSignOut, ...access }: ActionAccess & {
  profile: UserProfile;
  onSignOut: () => void;
}) {
  const [creating, setCreating] = useState(false);
  const [created, setCreated] = useState<UserProfile>();
  return (
    <div className="account-view">
      <dl className="account-details">
        <div><dt>Tên hiển thị</dt><dd>{profile.displayName?.trim() || "Chưa đặt tên"}</dd></div>
        <div><dt>Email</dt><dd>{profile.email}</dd></div>
        <div>
          <dt>Vai trò</dt>
          <dd><span className="account-role">{profile.role === "ADMIN" ? "Quản trị viên" : "Người dùng"}</span></dd>
        </div>
      </dl>
      <div className="operations-actions">
        {profile.role === "ADMIN" && <button className="media-button media-button--primary" type="button"
          aria-haspopup="dialog" onClick={() => setCreating(true)}>Tạo tài khoản người dùng</button>}
        <button className="media-button" type="button" onClick={onSignOut}>Đăng xuất</button>
      </div>
      {created && <div className="identity-notice">
        <p role="status">Đã tạo tài khoản <strong>{created.email}</strong>.</p>
        <a href="#thiet-bi">Mở danh mục để gán thiết bị</a>
      </div>}
      {creating && <CreateUserDialog {...access} onDismiss={() => setCreating(false)} onCreated={(user) => {
        setCreated(user);
        setCreating(false);
        access.onToast({ tone: "success", message: "Đã tạo tài khoản người dùng." });
      }} />}
    </div>
  );
}

export function AccountSkeleton() {
  return (
    <div className="account-view" role="status" aria-label="Đang tải hồ sơ tài khoản">
      <div className="account-details" aria-hidden="true">
        <div className="skeleton-field"><span className="skeleton-label" /><span className="skeleton-name" /></div>
        <div className="skeleton-field"><span className="skeleton-label" /><span className="skeleton-email" /></div>
        <div className="skeleton-field"><span className="skeleton-label" /><span className="skeleton-role" /></div>
      </div>
      <div className="skeleton-button" aria-hidden="true" />
    </div>
  );
}
