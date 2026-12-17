type ScheduleAssessment = { label: string; note?: string };

const scoreFormat = /^(?:([+-]?\d+)init\s*\/\s*)?([+-]?\d+)hard\s*\/\s*([+-]?\d+)soft$/;

export function assessSchedule(solverScore: string | null, entryCount: number): ScheduleAssessment {
  if (entryCount === 0) return { label: "Chưa có lượt phát" };

  const parts = solverScore?.trim().match(scoreFormat);
  if (!parts) return { label: "Chưa có đánh giá" };

  const [, initial = "0", hard, soft] = parts;
  if (BigInt(initial) < 0n || BigInt(hard) < 0n) return { label: "Lịch cần xem lại" };
  if (BigInt(soft) < 0n) return { label: "Lịch hợp lệ", note: "Một số tiêu chí tối ưu chưa đạt." };
  return { label: "Lịch hợp lệ" };
}
