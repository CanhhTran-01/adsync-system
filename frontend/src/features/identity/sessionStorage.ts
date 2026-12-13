export interface IdentitySession {
  accessToken: string;
  expiresAt: number;
}

const storageKey = "adsync.identity.session";

export function readSession(): IdentitySession | null {
  try {
    const saved = window.sessionStorage.getItem(storageKey);
    if (!saved) return null;

    const session = JSON.parse(saved) as Partial<IdentitySession> | null;
    if (typeof session?.accessToken === "string" && session.accessToken.length > 0
      && typeof session.expiresAt === "number" && Number.isFinite(session.expiresAt)) {
      return { accessToken: session.accessToken, expiresAt: session.expiresAt };
    }
  } catch {
    // Nếu trình duyệt chặn lưu trữ, người dùng vẫn có thể đăng nhập trong lần mở trang hiện tại.
  }
  return null;
}

export function saveSession(session: IdentitySession): boolean {
  try {
    window.sessionStorage.setItem(storageKey, JSON.stringify(session));
    return true;
  } catch {
    return false;
  }
}

export function clearSession(): void {
  try {
    window.sessionStorage.removeItem(storageKey);
  } catch {
    // Trạng thái đăng xuất trong ứng dụng vẫn được cập nhật khi không truy cập được bộ nhớ của tab.
  }
}
