import { formatAiReportTime } from "../../components/AiReportHistory";
import type { Details, Facts, SummaryStep } from "./operationsSummaryApi";

const commandStatus: Record<string, string> = {
  PENDING: "Chờ gửi", SENT: "Chờ ACK", ACKNOWLEDGED: "Đã ACK", FAILED: "Thất bại", EXPIRED: "Hết hạn",
};
const playbackStatus: Record<string, string> = {
  COMPLETED: "Hoàn tất", FAILED: "Thất bại", INTERRUPTED: "Gián đoạn", SKIPPED: "Bỏ qua",
};

export function OperationsDetailList({ step, facts, details }: {
  step: SummaryStep;
  facts: Partial<Facts>;
  details?: Partial<Details> | null;
}) {
  switch (step) {
    case "DEVICES":
      return <DetailTable label="Danh sách thiết bị" columns={["Thiết bị", "Mã", "Trạng thái", "Lần kết nối cuối"]}
        total={facts.devices?.total} rows={details?.devices?.map((row) => ({
          id: row.id, cells: [row.name, row.code, row.online ? "Trực tuyến" : "Ngoại tuyến", displayTime(row.lastSeenAt)],
        }))} />;
    case "ACKNOWLEDGEMENTS":
      return <DetailTable label="Lệnh gửi lịch" columns={["Thiết bị", "Trạng thái", "Tạo lệnh", "Nhận ACK"]}
        total={facts.acknowledgements?.total} rows={details?.acknowledgements?.map((row) => ({
          id: row.id, cells: [row.device, commandStatus[row.status] ?? row.status,
            displayTime(row.createdAt), displayTime(row.acknowledgedAt)],
        }))} />;
    case "PLAYBACK":
      return <DetailTable label="Nhật ký phát" columns={["Thiết bị", "Bắt đầu", "Kết thúc", "Kết quả"]}
        total={facts.playback?.recorded} rows={details?.playback?.map((row) => ({
          id: row.id, cells: [row.device, displayTime(row.startedAt), displayTime(row.endedAt),
            playbackStatus[row.result] ?? row.result],
        }))} />;
    case "SUMMARY": return null;
  }
}

function displayTime(value: string | null) {
  return value ? formatAiReportTime(value) : "—";
}

function DetailTable({ label, columns, total, rows }: {
  label: string;
  columns: string[];
  total?: number;
  rows?: { id: string; cells: string[] }[];
}) {
  if (!total) return null;
  if (!rows) return <p className="operations-note">Phiên này chỉ lưu số liệu tổng hợp.</p>;
  if (rows.length === 0) return null;
  return <>
    <div className="operations-table-scroll ai-detail-table" role="region" aria-label={label} tabIndex={0}>
      <table className="operations-table" aria-label={label}>
        <thead><tr>{columns.map((column) => <th key={column} scope="col">{column}</th>)}</tr></thead>
        <tbody>{rows.map(({ id, cells }) => <tr key={id}>
          <th scope="row">{cells[0]}</th>{cells.slice(1).map((value, index) => <td key={columns[index + 1]}>{value}</td>)}
        </tr>)}</tbody>
      </table>
    </div>
    {rows.length < total && <p className="operations-note">Hiển thị {rows.length} trong {total} bản ghi.</p>}
  </>;
}
