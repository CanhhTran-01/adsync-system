import { mediaStatuses } from "./api";
import type { MediaStatus } from "./api";

export function MediaStatusLabel({ status }: { status: MediaStatus }) {
  return <span className={`media-status media-status--${status.toLowerCase()}`}>{mediaStatuses[status]}</span>;
}
