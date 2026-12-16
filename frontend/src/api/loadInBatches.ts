export async function loadInBatches<T, R>(
  items: readonly T[], signal: AbortSignal, load: (item: T) => Promise<R>, batchSize = 6,
): Promise<R[]> {
  const results: R[] = [];
  for (let offset = 0; offset < items.length; offset += batchSize) {
    signal.throwIfAborted();
    results.push(...await Promise.all(items.slice(offset, offset + batchSize).map(load)));
  }
  signal.throwIfAborted();
  return results;
}
