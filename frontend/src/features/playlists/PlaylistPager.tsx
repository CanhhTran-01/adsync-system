import type { ApiPage } from "../../api/request";

export function PlaylistPager({ page, disabled, label, onPage }: {
  page: ApiPage<unknown>;
  disabled: boolean;
  label: string;
  onPage: (number: number) => void;
}) {
  if (page.totalPages < 2) return null;

  return (
    <nav className="playlist-pager" aria-label={label}>
      <button className="media-button" type="button" disabled={disabled || page.page === 0}
        onClick={() => onPage(page.page - 1)}>Trước</button>
      <span>Trang {page.page + 1} / {page.totalPages}</span>
      <button className="media-button" type="button"
        disabled={disabled || page.page >= Math.min(page.totalPages - 1, 100_000)}
        onClick={() => onPage(page.page + 1)}>Sau</button>
    </nav>
  );
}
