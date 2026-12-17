import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { deviceErrorMessage } from "./api";

export type DeviceAccess = ActionAccess;

export function useDeviceAction(access: DeviceAccess) {
  const action = useApiAction(access);
  return {
    busy: action.busy, errorMessage: action.failure?.message, errorCode: action.failure?.code, clearError: action.clearError,
    run: <T,>(submit: (signal: AbortSignal) => Promise<T>, onSuccess: (result: T) => void, fallback: string) =>
      action.run(submit, onSuccess, (error) => deviceErrorMessage(error, fallback)),
  };
}
