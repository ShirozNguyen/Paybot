"""
Prepaid card exchange service using direct outbound submission and status polling.
"""

import hashlib
import logging
from typing import Any, Dict
import httpx

log = logging.getLogger(__name__)


class CardExchangeService:
    """Submits and checks prepaid telecom/game cards against verified gateways."""

    PROVIDERS = {
        "thesieure": "https://thesieure.com/chargingws/v2",
        "gachthe1s": "https://gachthe1s.com/chargingws/v2",
        "gachthepro": "https://gachthepro.com/chargingws/v2",
        "gachthefast": "https://gachthefast.com/chargingws/v2",
        "card2k": "https://card2k.net/chargingws/v2",
    }

    def __init__(self, provider: str = "thesieure", partner_id: str = "", partner_key: str = ""):
        self.provider = provider.lower()
        self.partner_id = partner_id
        self.partner_key = partner_key

    def set_credentials(self, provider: str, partner_id: str, partner_key: str) -> None:
        self.provider = provider.lower().strip()
        self.partner_id = partner_id.strip()
        self.partner_key = partner_key.strip()

    def generate_sign(self, pin: str, serial: str) -> str:
        raw = f"{self.partner_key}{pin}{serial}"
        return hashlib.md5(raw.encode("utf-8")).hexdigest()

    def _resolve_url(self) -> str:
        if self.provider.startswith("http://") or self.provider.startswith("https://"):
            return self.provider
        return self.PROVIDERS.get(self.provider, self.PROVIDERS["thesieure"])

    async def submit_card(self, telco: str, pin: str, serial: str, amount: int, request_id: str) -> Dict[str, Any]:
        return await self._call_gateway("charging", telco, pin, serial, amount, request_id)

    async def check_card(self, telco: str, pin: str, serial: str, amount: int, request_id: str) -> Dict[str, Any]:
        return await self._call_gateway("check", telco, pin, serial, amount, request_id)

    async def _call_gateway(self, command: str, telco: str, pin: str, serial: str, amount: int, request_id: str) -> Dict[str, Any]:
        if not self.partner_id or not self.partner_key:
            return {"status": "error", "message": "Card gateway Partner ID or Partner Key is not configured."}

        url = self._resolve_url()
        payload = {
            "telco": telco.upper(),
            "code": pin,
            "serial": serial,
            "amount": amount,
            "request_id": request_id,
            "partner_id": self.partner_id,
            "sign": self.generate_sign(pin, serial),
            "command": command,
        }
        try:
            async with httpx.AsyncClient(timeout=15.0) as client:
                resp = await client.post(url, json=payload)
                if resp.status_code == 200:
                    return resp.json()
                return {"status": "error", "message": f"Gateway returned HTTP {resp.status_code}"}
        except Exception as e:
            log.error("[CardExchangeService] Gateway %s error: %s", command, e)
            return {"status": "error", "message": str(e)}
