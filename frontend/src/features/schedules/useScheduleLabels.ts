import { useCallback, useMemo } from "react";
import { loadInBatches } from "../../api/loadInBatches";
import { ApiRequestError } from "../../api/request";
import type { WorkspaceAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { requestCampaign } from "../campaigns/api";
import { requestDevice } from "../devices/api";
import { requestMediaDetail } from "../media/api";

type LabelTarget = { deviceId: string; campaignId?: string; mediaId?: string };
export type ScheduleLabels = Map<string, string>;

export function useScheduleLabels(access: WorkspaceAccess, items: LabelTarget[]) {
  const labels = useMemo<ScheduleLabels>(() => new Map(), [access.accessToken]);
  const load = useCallback(async (signal: AbortSignal) => {
    const token = access.accessToken;
    const loads = new Map<string, () => Promise<string>>();
    for (const { deviceId, campaignId, mediaId } of items) {
      loads.set(deviceId, async () => (await requestDevice(token, deviceId, signal)).name);
      if (campaignId) loads.set(campaignId, async () => (await requestCampaign(token, campaignId, signal)).campaign.name);
      if (mediaId) loads.set(mediaId, async () => (await requestMediaDetail(token, mediaId, signal)).originalName);
    }
    await loadInBatches(Array.from(loads).filter(([id]) => !labels.has(id)), signal, async ([id, request]) => {
      try {
        const name = await request();
        signal.throwIfAborted();
        labels.set(id, name);
      } catch (error) {
        if (signal.aborted || (error instanceof ApiRequestError && error.status === 401)) throw error;
        // Giữ mã định danh nếu tài nguyên đã bị xóa hoặc tạm thời không truy cập được.
      }
    });
    return labels;
  }, [access.accessToken, items, labels]);
  const { state } = useApiQuery(load, access.onSessionExpired);
  return state.status === "ready" ? state.data : labels;
}
