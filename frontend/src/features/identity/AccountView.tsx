import type { UserProfile } from "./api";

export function AccountView({ profile, onSignOut }: { profile: UserProfile; onSignOut: () => void }) {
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
      <button className="identity-button identity-button--secondary" type="button" onClick={onSignOut}>
        Đăng xuất
      </button>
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
