export async function openDeviceDirectory(storage, deviceId) {
  const root = await storage.getDirectory();
  const devices = await root.getDirectoryHandle("adsync-simulator", { create: true });
  return devices.getDirectoryHandle(deviceId, { create: true });
}

export async function writeAtomicFile(file, data, beforeCommit = () => {}) {
  const writable = await file.createWritable();
  try {
    await writable.write(data);
    beforeCommit();
    await writable.close();
  } catch (error) {
    await writable.abort().catch(() => {});
    throw error;
  }
}
