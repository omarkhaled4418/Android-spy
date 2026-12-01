"""Notification-related routes: record, batch record, list, and clear."""

import logging
import uuid
from datetime import datetime, timezone
from typing import List, Optional, Union

from fastapi import APIRouter, Depends, HTTPException, Query, status

from ..auth import verify_api_key
from ..database import get_db
from ..models import (
    NotificationBatchRequest,
    NotificationBatchResponse,
    NotificationCreate,
    NotificationCreateResponse,
    NotificationInfo,
    NotificationListResponse,
)

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/api/notifications", tags=["notifications"])


@router.post("", response_model=NotificationCreateResponse)
async def create_notification(
    body: NotificationCreate,
    _key: str = Depends(verify_api_key),
):
    """Receive and record a single notification captured from a device."""
    db = await get_db()
    now = datetime.now(timezone.utc).isoformat()
    notification_id = str(uuid.uuid4())
    post_time = body.post_time or now

    # Ensure device exists, or auto-register minimal placeholder if needed
    row = await db.execute("SELECT device_id FROM devices WHERE device_id = ?", (body.device_id,))
    device = await row.fetchone()
    if not device:
        logger.info("Auto-registering placeholder for device %s from notification", body.device_id)
        await db.execute(
            """INSERT INTO devices
               (device_id, device_name, device_model, android_version, app_version, is_online, last_seen, registered_at)
               VALUES (?, ?, ?, ?, ?, 1, ?, ?)""",
            (
                body.device_id,
                "Unknown Android Device",
                "Android",
                "Unknown",
                "1.0.0",
                now,
                now,
            ),
        )

    await db.execute(
        """INSERT INTO notifications
           (id, device_id, package_name, app_name, title, content, post_time, created_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
        (
            notification_id,
            body.device_id,
            body.package_name,
            body.app_name or body.package_name,
            body.title or "",
            body.content or "",
            post_time,
            now,
        ),
    )
    await db.commit()

    logger.info(
        "Notification recorded for device %s: [%s] %s - %s",
        body.device_id,
        body.app_name or body.package_name,
        body.title or "",
        body.content or "",
    )

    return NotificationCreateResponse(
        success=True,
        notification_id=notification_id,
        message="Notification saved successfully",
    )


@router.post("/batch", response_model=NotificationBatchResponse)
async def create_notifications_batch(
    body: Union[NotificationBatchRequest, List[NotificationCreate]],
    _key: str = Depends(verify_api_key),
):
    """Receive and record a batch of notifications."""
    db = await get_db()
    now = datetime.now(timezone.utc).isoformat()

    if isinstance(body, NotificationBatchRequest):
        items = body.notifications
    else:
        items = body

    if not items:
        return NotificationBatchResponse(
            success=True,
            count=0,
            message="No notifications provided",
        )

    device_id = items[0].device_id
    # Ensure device exists
    row = await db.execute("SELECT device_id FROM devices WHERE device_id = ?", (device_id,))
    device = await row.fetchone()
    if not device:
        await db.execute(
            """INSERT INTO devices
               (device_id, device_name, device_model, android_version, app_version, is_online, last_seen, registered_at)
               VALUES (?, ?, ?, ?, ?, 1, ?, ?)""",
            (
                device_id,
                "Unknown Android Device",
                "Android",
                "Unknown",
                "1.0.0",
                now,
                now,
            ),
        )

    inserted = 0
    for item in items:
        nid = str(uuid.uuid4())
        post_time = item.post_time or now
        await db.execute(
            """INSERT INTO notifications
               (id, device_id, package_name, app_name, title, content, post_time, created_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                nid,
                item.device_id,
                item.package_name,
                item.app_name or item.package_name,
                item.title or "",
                item.content or "",
                post_time,
                now,
            ),
        )
        inserted += 1

    await db.commit()
    logger.info("Recorded %d notifications in batch for device %s", inserted, device_id)

    return NotificationBatchResponse(
        success=True,
        count=inserted,
        message=f"Recorded {inserted} notifications",
    )


@router.get("", response_model=NotificationListResponse)
async def list_all_notifications(
    device_id: Optional[str] = Query(None, description="Optional device ID filter"),
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    _key: str = Depends(verify_api_key),
):
    """List notifications across all devices or filtered by device_id."""
    db = await get_db()

    if device_id:
        count_cursor = await db.execute(
            "SELECT COUNT(*) FROM notifications WHERE device_id = ?", (device_id,)
        )
        total = (await count_cursor.fetchone())[0]

        cursor = await db.execute(
            """SELECT id, device_id, package_name, app_name, title, content, post_time, created_at
               FROM notifications
               WHERE device_id = ?
               ORDER BY post_time DESC, created_at DESC
               LIMIT ? OFFSET ?""",
            (device_id, limit, offset),
        )
    else:
        count_cursor = await db.execute("SELECT COUNT(*) FROM notifications")
        total = (await count_cursor.fetchone())[0]

        cursor = await db.execute(
            """SELECT id, device_id, package_name, app_name, title, content, post_time, created_at
               FROM notifications
               ORDER BY post_time DESC, created_at DESC
               LIMIT ? OFFSET ?""",
            (limit, offset),
        )

    rows = await cursor.fetchall()
    notifications = [
        NotificationInfo(
            id=row["id"],
            device_id=row["device_id"],
            package_name=row["package_name"],
            app_name=row["app_name"],
            title=row["title"],
            content=row["content"],
            post_time=row["post_time"],
            created_at=row["created_at"],
        )
        for row in rows
    ]

    return NotificationListResponse(
        notifications=notifications,
        total=total,
    )


@router.get("/{device_id}", response_model=NotificationListResponse)
async def get_device_notifications(
    device_id: str,
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    _key: str = Depends(verify_api_key),
):
    """Get notifications for a specific device, newest first."""
    return await list_all_notifications(
        device_id=device_id,
        limit=limit,
        offset=offset,
        _key=_key,
    )


@router.delete("/{device_id}")
async def clear_device_notifications(
    device_id: str,
    _key: str = Depends(verify_api_key),
):
    """Clear all recorded notifications for a device."""
    db = await get_db()
    cursor = await db.execute(
        "DELETE FROM notifications WHERE device_id = ?", (device_id,)
    )
    deleted = cursor.rowcount
    await db.commit()
    logger.info("Cleared %d notifications for device %s", deleted, device_id)
    return {"success": True, "deleted": deleted, "message": f"Cleared {deleted} notifications"}
