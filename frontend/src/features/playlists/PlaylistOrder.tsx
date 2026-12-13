import { useState } from "react";
import type { DragEvent } from "react";
import { mediaTypes } from "../media/api";
import type { PlaylistItem } from "./api";

export function PlaylistOrder({ items, canEdit, disabled, onMove, onRemove }: {
  items: PlaylistItem[];
  canEdit: boolean;
  disabled: boolean;
  onMove: (sourceId: string, targetId: string) => void;
  onRemove: (itemId: string) => void;
}) {
  const [dragged, setDragged] = useState<string | null>(null);
  const [target, setTarget] = useState<string | null>(null);
  const draggedIndex = items.findIndex((item) => item.itemId === dragged);

  function stopDrag() {
    setDragged(null);
    setTarget(null);
  }

  function startDrag(event: DragEvent<HTMLElement>, itemId: string) {
    if (disabled) {
      event.preventDefault();
      return;
    }
    event.dataTransfer.effectAllowed = "move";
    event.dataTransfer.setData("text/plain", itemId);
    const row = event.currentTarget.closest("li");
    if (row) event.dataTransfer.setDragImage(row, 16, 16);
    setDragged(itemId);
  }

  function dragOver(event: DragEvent<HTMLElement>, itemId: string) {
    if (disabled || !dragged) return;
    event.preventDefault();
    event.dataTransfer.dropEffect = itemId === dragged ? "none" : "move";
    setTarget(itemId === dragged ? null : itemId);
  }

  function drop(event: DragEvent<HTMLElement>, itemId: string) {
    if (disabled || !dragged) return;
    event.preventDefault();
    if (dragged !== itemId) onMove(dragged, itemId);
    stopDrag();
  }

  return (
    <ol className="playlist-order" aria-label="Thứ tự phát" role="list">
      {items.map((item, index) => <li key={item.itemId} className="playlist-order-row"
        data-dragged={item.itemId === dragged || undefined}
        data-drop={item.itemId === target ? (draggedIndex > index ? "before" : "after") : undefined}
        onDragOver={canEdit ? (event) => dragOver(event, item.itemId) : undefined}
        onDragLeave={(event) => {
          const related = event.relatedTarget;
          if (item.itemId === target && !(related instanceof Node && event.currentTarget.contains(related))) {
            setTarget(null);
          }
        }}
        onDrop={canEdit ? (event) => drop(event, item.itemId) : undefined}>
        {canEdit && items.length > 1 && <span className="playlist-drag-handle" draggable={!disabled} aria-hidden="true"
          onDragStart={(event) => startDrag(event, item.itemId)} onDragEnd={stopDrag}>⠿</span>}
        <span className="playlist-position">{index + 1}</span>
        <div className="playlist-file">
          <strong>{item.originalName}</strong>
          <span>{mediaTypes[item.mediaType]}</span>
        </div>
        {canEdit && <div className="playlist-row-actions">
          {items.length > 1 && <>
            <MoveButton direction="up" disabled={disabled} item={item} targetItem={items[index - 1]} onMove={onMove} />
            <MoveButton direction="down" disabled={disabled} item={item} targetItem={items[index + 1]} onMove={onMove} />
          </>}
          <button className="media-button" type="button" disabled={disabled}
            aria-label={`Gỡ ${item.originalName} ở vị trí ${index + 1}`}
            onClick={() => onRemove(item.itemId)}>Gỡ</button>
        </div>}
      </li>)}
    </ol>
  );
}

function MoveButton({ direction, disabled, item, targetItem, onMove }: {
  direction: "up" | "down";
  disabled: boolean;
  item: PlaylistItem;
  targetItem: PlaylistItem | undefined;
  onMove: (sourceId: string, targetId: string) => void;
}) {
  const up = direction === "up";
  return (
    <button className="media-button playlist-move-button" type="button" aria-disabled={disabled || !targetItem}
      aria-label={`Di chuyển ${item.originalName} ${up ? "lên" : "xuống"}`}
      onClick={() => {
        if (!disabled && targetItem) onMove(item.itemId, targetItem.itemId);
      }}>{up ? "↑" : "↓"}</button>
  );
}
