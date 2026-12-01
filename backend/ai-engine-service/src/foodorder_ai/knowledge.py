"""固定合成语料的本地检索与可核查摘录；不读取 docs、用户数据或远程链接。"""

import re
import unicodedata
from dataclasses import dataclass
from datetime import UTC, datetime
from importlib.resources import files
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator

STOP_TERMS = {"测试", "规则", "说明", "怎么", "如何", "什么", "是否", "哪里", "查看", "可以"}


def terms(text: str) -> frozenset[str]:
    text = unicodedata.normalize("NFKC", text).casefold()
    result = set(re.findall(r"[a-z0-9_]+", text))
    for run in re.findall(r"[\u3400-\u9fff]+", text):
        result.update(run[index : index + 2] for index in range(len(run) - 1))
    return frozenset(result - STOP_TERMS)


def normalized(text: str) -> str:
    return "".join(re.findall(r"[\w\u3400-\u9fff]", unicodedata.normalize("NFKC", text).casefold()))


class SourceModel(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, frozen=True, hide_input_in_errors=True)


class Chunk(SourceModel):
    id: str = Field(pattern=r"^[a-z0-9-]{1,64}$")
    policyKey: str = Field(pattern=r"^[a-z0-9-]{1,64}$")
    questions: tuple[str, ...] = Field(min_length=1, max_length=5)
    keywords: tuple[str, ...] = Field(min_length=1, max_length=20)
    text: str = Field(min_length=1, max_length=500)


class Document(SourceModel):
    id: str = Field(pattern=r"^test-[a-z0-9-]{1,59}$")
    version: str = Field(pattern=r"^[1-9][0-9]{0,4}$")
    title: str = Field(min_length=1, max_length=80)
    source: str = Field(min_length=1, max_length=80)
    role: Literal["USER", "MERCHANT"]
    validFrom: str
    validUntil: str
    chunks: tuple[Chunk, ...] = Field(min_length=1, max_length=8)

    @model_validator(mode="after")
    def valid_metadata(self):
        start, end = datetime.fromisoformat(self.validFrom), datetime.fromisoformat(self.validUntil)
        if start.tzinfo is None or end.tzinfo is None or start >= end:
            raise ValueError("invalid source validity interval")
        values = [self.title, self.source]
        for chunk in self.chunks:
            values.extend([chunk.text, *chunk.questions, *chunk.keywords])
        if any(
            len(value) > 500 or re.search(r"https?://|www\.|javascript:|data:|file:", value, re.I)
            for value in values
        ):
            raise ValueError("source text exceeds budget or contains unsupported links")
        return self

    def active(self, now: datetime) -> bool:
        return (
            datetime.fromisoformat(self.validFrom) <= now < datetime.fromisoformat(self.validUntil)
        )


class Corpus(SourceModel):
    revision: str = Field(pattern=r"^[a-z0-9-]{1,64}$")
    classification: Literal["synthetic_test_only"]
    documents: tuple[Document, ...] = Field(min_length=1, max_length=24)

    @model_validator(mode="after")
    def unique_sources(self):
        identities = [(document.id, document.version) for document in self.documents]
        chunks = [chunk.id for document in self.documents for chunk in document.chunks]
        if len(set(identities)) != len(identities) or len(set(chunks)) != len(chunks):
            raise ValueError("duplicate source identity")
        return self


@dataclass(frozen=True)
class Excerpt:
    document: Document
    chunk: Chunk


@dataclass(frozen=True)
class Retrieval:
    status: Literal["ok", "none", "stale", "conflict"]
    hits: tuple[Excerpt, ...] = ()


def literal(text: str) -> str:
    return re.sub(r"([\\`*_{}\[\]()<>#!|.])", r"\\\1", text)


class RuleIndex:
    def __init__(self, corpus: Corpus):
        self.corpus = corpus
        self.entries = tuple(
            Excerpt(doc, chunk) for doc in corpus.documents for chunk in doc.chunks
        )
        self.by_id = {entry.chunk.id: entry for entry in self.entries}

    @classmethod
    def bundled(cls):
        try:
            raw = files("foodorder_ai").joinpath("knowledge", "test-corpus.json").read_text("utf-8")
            return cls(Corpus.model_validate_json(raw))
        except (OSError, ValueError):
            raise ValueError("Invalid bundled test knowledge corpus") from None

    def search(self, question: str, *, now: datetime, exact: bool = False) -> Retrieval:
        if now.tzinfo is None:
            raise ValueError("retrieval clock must include timezone")
        query = terms(question)
        scored = []
        for entry in self.entries:
            if entry.document.role != "USER":
                continue
            chunk = entry.chunk
            identical = any(
                normalized(question) == normalized(sample) for sample in chunk.questions
            )
            matched = query & terms(" ".join(chunk.keywords))
            if (exact and not identical) or (not exact and not matched and not identical):
                continue
            score = 100 * identical + 5 * len(matched) + len(query & terms(chunk.text))
            scored.append((score, entry))
        active = [(score, entry) for score, entry in scored if entry.document.active(now)]
        if not active:
            return Retrieval("stale" if scored else "none")
        active.sort(key=lambda pair: (-pair[0], pair[1].chunk.id))
        selected = tuple(entry for score, entry in active if score >= active[0][0] * 0.75)[:2]
        for chosen in selected:
            variants = {
                entry.chunk.text
                for entry in self.entries
                if entry.document.role == "USER"
                and entry.document.active(now)
                and entry.chunk.policyKey == chosen.chunk.policyKey
            }
            if len(variants) > 1:
                return Retrieval("conflict")
        return Retrieval("ok", selected)

    def render(self, result: Retrieval, *, now: datetime) -> str:
        banner = "【测试语料，仅用于联调，不构成实际平台规则】"
        refusals = {
            "none": "没有找到适用于当前用户的可核查资料。请到订单页面核实或咨询人工。",
            "stale": "匹配的测试资料已过期或尚未生效，不能作为当前规则。请核实有效资料。",
            "conflict": (
                "匹配的测试资料存在冲突，不能据此承诺条件、赔付或到账时间。请咨询人工核实。"
            ),
        }
        if result.status != "ok":
            if result.hits:
                raise ValueError("non-success retrieval cannot cite sources")
            return banner + "\n\n" + refusals[result.status]
        if not 1 <= len(result.hits) <= 2:
            raise ValueError("invalid source count")
        sections = [banner, "以下是当前适用测试资料的原文摘录："]
        for hit in result.hits:
            if (
                self.by_id.get(hit.chunk.id) != hit
                or hit.document.role != "USER"
                or not hit.document.active(now)
            ):
                raise ValueError("unverified source")
            doc, chunk = hit.document, hit.chunk
            quote = "\n".join("> " + literal(line) for line in chunk.text.splitlines())
            source = (
                f"来源：{doc.title}；文档 {doc.id}；版本 {doc.version}；片段 {chunk.id}；"
                f"适用期 {doc.validFrom[:10]} 至 {doc.validUntil[:10]}（结束日不含）；{doc.source}"
            )
            sections.extend([quote, literal(source)])
        return "\n\n".join(sections)

    def answer(self, question: str, *, now: datetime | None = None) -> str:
        now = now or datetime.now(UTC)
        return self.render(self.search(question, now=now), now=now)
