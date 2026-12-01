from decimal import Decimal
from typing import Literal
from urllib.parse import urlparse

from pydantic import Field, SecretStr, field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    # 禁止自动读取 .env，防止把整仓业务凭据带入实验服务。
    model_config = SettingsConfigDict(
        env_prefix="AI_ENGINE_",
        extra="ignore",
        hide_input_in_errors=True,
        populate_by_name=True,
        env_file=None,
    )

    internal_token: SecretStr = Field(validation_alias="AI_CHAT_TO_AI_ENGINE_INTERNAL_TOKEN")
    provider: Literal["fake", "deepseek"] = "fake"
    assistance_mode: Literal["baseline", "test-guided"] = "baseline"
    model_api_key: SecretStr | None = None
    model_base_url: str = "https://api.deepseek.com"
    model: str = "deepseek-chat"
    max_concurrent: int = Field(default=2, ge=1, le=8)
    step_timeout_ms: int = Field(default=25000, ge=1, le=300000)
    idle_timeout_ms: int = Field(default=30000, ge=1, le=30000)
    max_attempts: int = Field(default=1, ge=1, le=2)
    input_cost_per_million: Decimal | None = Field(default=None, ge=0, le=1000000)
    output_cost_per_million: Decimal | None = Field(default=None, ge=0, le=1000000)
    cost_currency: Literal["CNY", "USD"] = "CNY"

    @field_validator("internal_token")
    @classmethod
    def strong_token(cls, value: SecretStr) -> SecretStr:
        token = value.get_secret_value()
        if len(token) < 32 or not token.strip() or "change-me" in token.lower():
            raise ValueError("a unique internal token of at least 32 characters is required")
        return value

    @model_validator(mode="after")
    def validate_provider(self):
        url = urlparse(self.model_base_url)
        if url.scheme != "https" or not url.hostname or url.username or url.password:
            raise ValueError("model base URL must be an HTTPS endpoint without credentials")
        if url.query or url.fragment:
            raise ValueError("model base URL must not contain query or fragment")
        if self.provider == "deepseek" and (
            self.model_api_key is None or not self.model_api_key.get_secret_value().strip()
        ):
            raise ValueError("deepseek provider requires a model API key")
        return self
