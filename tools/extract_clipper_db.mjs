#!/usr/bin/env node
/**
 * Lossless extractor for legacy Clipper+ (fi.rojekti.clipper) Clipper2.sqlite3.
 * Merges `clippings` (Room table) with `clippings_v4` (legacy table) to recover
 * dropped null-timestamp records and `last_modified` timestamps.
 *
 * Usage:
 *   node tools/extract_clipper_db.mjs <path-to-Clipper2.sqlite3> <output-json-path>
 */
import { DatabaseSync } from 'node:sqlite';
import fs from 'node:fs';
import path from 'node:path';

const SENSITIVE_LIST_NAMES = new Set(['密码', '卡号', '地址', 'password', 'passwords', 'bank', 'secret']);

function normalizeTimestampMs(raw) {
  if (raw == null || !Number.isFinite(Number(raw))) return null;
  const num = Number(raw);
  if (num <= 0) return null;
  // Seconds (< 1e11) -> milliseconds
  return num < 100_000_000_000 ? num * 1000 : num;
}

function detectContentType(text) {
  const trimmed = (text || '').trim();
  if (!trimmed) return 'TEXT';
  if (/^https?:\/\/\S+$/i.test(trimmed)) return 'URL';
  if (/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(trimmed)) return 'EMAIL';
  if (/^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(trimmed)) return 'COLOR';
  if (/^\+?[0-9][0-9\s-]{6,18}[0-9]$/.test(trimmed) && !trimmed.includes('\n')) return 'PHONE';
  if (
    trimmed.includes('```') ||
    /^\s*(import |export |function |class |def |SELECT |CREATE |curl |adb |git |const |let |var )/m.test(trimmed)
  ) {
    return 'CODE';
  }
  return 'TEXT';
}

function extractClipperDatabase(dbPath, outputJsonPath) {
  if (!fs.existsSync(dbPath)) {
    throw new Error(`Database file not found: ${dbPath}`);
  }

  const db = new DatabaseSync(dbPath, { readOnly: true });
  try {
    const integrity = db.prepare('PRAGMA integrity_check').get();
    if (!integrity || integrity.integrity_check !== 'ok') {
      throw new Error(`SQLite integrity check failed: ${JSON.stringify(integrity)}`);
    }

    const tables = new Set(
      db.prepare("SELECT name FROM sqlite_master WHERE type='table'").all().map(r => r.name)
    );

    if (!tables.has('lists')) {
      throw new Error('Missing `lists` table in SQLite database.');
    }

    const rawLists = db.prepare('SELECT _id, name, position, clipboard FROM lists ORDER BY position ASC, _id ASC').all();
    const listModifiedMap = new Map();
    if (tables.has('lists_v4')) {
      for (const r of db.prepare('SELECT _id, last_modified FROM lists_v4').all()) {
        listModifiedMap.set(r._id, normalizeTimestampMs(r.last_modified));
      }
    }

    const validListIds = new Set(rawLists.map(l => l._id));
    const lists = rawLists.map((l, idx) => ({
      legacyId: l._id,
      name: String(l.name ?? '').trim() || `List ${l._id}`,
      position: Number.isFinite(Number(l.position)) ? Number(l.position) : idx,
      isClipboard: Boolean(l.clipboard),
      isLocked: SENSITIVE_LIST_NAMES.has(String(l.name ?? '').trim().toLowerCase()) ||
        SENSITIVE_LIST_NAMES.has(String(l.name ?? '').trim()),
      updatedAt: listModifiedMap.get(l._id) ?? null,
    }));

    // Build lookup from clippings_v4 for last_modified and any dropped rows
    const v4Rows = tables.has('clippings_v4')
      ? db.prepare('SELECT _id, list_id, title, contents, pinned, position, timestamp, last_modified FROM clippings_v4 ORDER BY _id ASC').all()
      : [];

    const clippingsRows = tables.has('clippings')
      ? db.prepare('SELECT _id, list_id, title, contents, pinned, position, timestamp FROM clippings ORDER BY _id ASC').all()
      : [];

    const makeKey = r => `${r.list_id}\u0000${r.title ?? ''}\u0000${r.contents ?? ''}`;
    const v4ByKey = new Map();
    for (const r of v4Rows) {
      const k = makeKey(r);
      if (!v4ByKey.has(k)) v4ByKey.set(k, []);
      v4ByKey.get(k).push(r);
    }

    const mergedClips = [];
    const matchedV4Ids = new Set();

    for (const r of clippingsRows) {
      const k = makeKey(r);
      const candidates = v4ByKey.get(k);
      let matchedV4 = null;
      if (candidates && candidates.length > 0) {
        matchedV4 = candidates.find(c => !matchedV4Ids.has(c._id)) || candidates[0];
        if (matchedV4) matchedV4Ids.add(matchedV4._id);
      }

      const createdAt = normalizeTimestampMs(r.timestamp) ?? normalizeTimestampMs(matchedV4?.timestamp) ?? Date.now();
      const updatedAt = normalizeTimestampMs(matchedV4?.last_modified) ?? createdAt;
      const content = String(r.contents ?? '');
      const rawTitle = r.title == null ? '' : String(r.title);
      const customTitle = rawTitle && rawTitle !== content ? rawTitle : null;

      mergedClips.push({
        legacyId: r._id,
        listLegacyId: validListIds.has(r.list_id) ? r.list_id : 1,
        title: customTitle,
        content,
        isPinned: Boolean(r.pinned),
        isFavorite: false,
        position: Number.isFinite(Number(r.position)) ? Number(r.position) : 0,
        createdAt,
        updatedAt: Math.max(createdAt, updatedAt),
        contentType: detectContentType(content),
        recoveredFromV4: false,
      });
    }

    // Recover any rows present in clippings_v4 but dropped during Clipper+ Room migration
    let recoveredCount = 0;
    for (const r of v4Rows) {
      if (matchedV4Ids.has(r._id)) continue;
      const content = String(r.contents ?? '');
      if (!content && !r.title) continue;
      const rawTitle = r.title == null ? '' : String(r.title);
      const customTitle = rawTitle && rawTitle !== content ? rawTitle : null;
      const fallbackTs = normalizeTimestampMs(r.timestamp) ?? normalizeTimestampMs(r.last_modified) ?? 1715958002000;
      const updatedAt = normalizeTimestampMs(r.last_modified) ?? fallbackTs;

      mergedClips.push({
        legacyId: 100000 + r._id,
        listLegacyId: validListIds.has(r.list_id) ? r.list_id : 1,
        title: customTitle,
        content,
        isPinned: Boolean(r.pinned),
        isFavorite: false,
        position: Number.isFinite(Number(r.position)) ? Number(r.position) : 0,
        createdAt: fallbackTs,
        updatedAt: Math.max(fallbackTs, updatedAt),
        contentType: detectContentType(content),
        recoveredFromV4: true,
      });
      recoveredCount++;
    }

    const payload = {
      schemaVersion: 1,
      format: 'clipvault-migration',
      sourceApp: 'fi.rojekti.clipper',
      exportedAt: Date.now(),
      stats: {
        listCount: lists.length,
        clipCount: mergedClips.length,
        recoveredFromV4Count: recoveredCount,
      },
      lists,
      clips: mergedClips,
    };

    fs.mkdirSync(path.dirname(outputJsonPath), { recursive: true });
    fs.writeFileSync(outputJsonPath, JSON.stringify(payload, null, 2), 'utf8');

    // Print metadata summary only (never print user clip contents!)
    console.log(JSON.stringify({
      status: 'ok',
      outputJsonPath,
      fileBytes: fs.statSync(outputJsonPath).size,
      stats: payload.stats,
      lockedListsSuggested: lists.filter(l => l.isLocked).map(l => l.name),
      contentTypeBreakdown: mergedClips.reduce((acc, c) => {
        acc[c.contentType] = (acc[c.contentType] || 0) + 1;
        return acc;
      }, {}),
    }, null, 2));
  } finally {
    db.close();
  }
}

const [, , dbArg, outArg] = process.argv;
if (!dbArg || !outArg) {
  console.error('Usage: node tools/extract_clipper_db.mjs <Clipper2.sqlite3> <output.json>');
  process.exit(1);
}
extractClipperDatabase(dbArg, outArg);
