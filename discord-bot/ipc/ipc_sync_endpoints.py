"""
Internal IPC endpoints receiving configuration sync and payment alerts from Paybot servers.
Enforces fail-closed X-Secret-Key authentication on every mutating endpoint.
"""

import hmac
import logging
from fastapi import APIRouter, Header, HTTPException, Request
from fastapi.responses import JSONResponse

log = logging.getLogger(__name__)


class IpcSyncEndpoints:
    """Defines authenticated internal HTTP routes for Minecraft-to-Discord IPC."""

    def __init__(self, config_manager, sync_bridge, reward_notifier):
        self.config_manager = config_manager
        self.sync_bridge = sync_bridge
        self.reward_notifier = reward_notifier
        self.router = APIRouter(prefix="/internal")
        self._register_routes()

    def _require_secret(self, provided_key: str) -> None:
        expected_key = (self.config_manager.get("ipc", "secret_key", "") or "").strip()
        # Fail-closed: reject if secret_key is missing OR does not match
        if not expected_key or not provided_key or not hmac.compare_digest(provided_key.strip(), expected_key):
            raise HTTPException(status_code=403, detail="Forbidden: Missing or invalid IPC secret key.")

    def _register_routes(self) -> None:
        @self.router.get("/status")
        async def handle_status():
            return {
                "status": "online",
                "companion": "Paybot Discord Companion",
                "version": "8.0.0",
            }

        @self.router.post("/sync-from-game")
        async def handle_sync_from_game(request: Request, x_secret_key: str = Header(None)):
            self._require_secret(x_secret_key or "")
            try:
                payload = await request.json()
                success = self.sync_bridge.apply_sync_from_game(payload)
                return {"success": success, "message": "Synced successfully"}
            except Exception as e:
                log.error("[IpcSyncEndpoints] Sync error: %s", e)
                return JSONResponse(status_code=400, content={"success": False, "error": str(e)})

        @self.router.post("/notify-payment")
        async def handle_notify_payment(request: Request, x_secret_key: str = Header(None)):
            self._require_secret(x_secret_key or "")
            try:
                data = await request.json()
                player_name = data.get("player_name", "Unknown")
                tx_type = data.get("tx_type", "BANK")
                amount = int(data.get("amount", 0))
                code = data.get("code", "")

                success = await self.reward_notifier.send_payment_notification(
                    player_name, tx_type, amount, code
                )
                return {"success": success}
            except Exception as e:
                log.error("[IpcSyncEndpoints] Notification error: %s", e)
                return JSONResponse(status_code=400, content={"success": False, "error": str(e)})
