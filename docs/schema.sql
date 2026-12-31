-- 中V音乐 索引库结构（与 App 端约定，v0.2 数据层按此读）
CREATE TABLE videos (
    bvid TEXT PRIMARY KEY, aid INTEGER, title TEXT, up_name TEXT, up_mid INTEGER,
    pubdate INTEGER,   -- unix 秒(UTC)，展示 +8h
    duration INTEGER, cover TEXT, play INTEGER, tags TEXT, desc TEXT, singers TEXT,
    source_kw TEXT, fetched_at INTEGER, status INTEGER DEFAULT 0, typename TEXT,
    title_key TEXT     -- 去重用，App 不用读
);
CREATE UNIQUE INDEX ux_videos_titlekey ON videos(title_key);
CREATE INDEX idx_videos_pubdate ON videos(pubdate);
CREATE INDEX idx_videos_up ON videos(up_mid);
CREATE INDEX idx_videos_play ON videos(play);
CREATE INDEX idx_videos_status ON videos(status);

CREATE TABLE makers (up_mid INTEGER PRIMARY KEY, up_name TEXT, count INTEGER);
CREATE INDEX idx_makers_count ON makers(count DESC);

CREATE TABLE video_singers (bvid TEXT NOT NULL, singer TEXT NOT NULL, PRIMARY KEY (bvid, singer));
CREATE INDEX idx_vs_singer ON video_singers(singer);

CREATE VIRTUAL TABLE videos_fts USING fts5(title, tags, content='videos', content_rowid='rowid', tokenize='trigram');

-- 查询约定
-- 1) FTS trigram 查询词必须 >= 3 字
-- 2) 2 字词（星尘/言和/心华等）走 video_singers.singer = ? 或 title LIKE '%xx%'
-- 3) 按歌姬查一律走 video_singers
-- 4) 按北京时间筛年份：strftime('%s','2024-01-01','-8 hours')
