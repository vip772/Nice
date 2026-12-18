package com.nice.mm.runtime.config;

/** One ephemeral quote operation; media crosses the bridge through read-only file descriptors. */
public final class QuoteXiaoweiProtocol {
    public static final String EXTRA = "quote_xiaowei";
    public static final int VERSION = 2;
    public static final int CLOSE = 0;
    public static final int CONNECT = 1;
    public static final int STATE = 2;
    public static final int SEND = 3;
    public static final int PRESENTATION = 4;
    public static final int ANSWER_DRAWN = 5;
    public static final int CHECK_IMAGE = 6;
    public static final String TEXT_REPLY = "textReply";

    public static final String VERSION_KEY = "version";
    public static final String OPERATION = "operationId";
    public static final String REVISION = "revision";
    public static final String REPLY = "reply";
    public static final String STATUS = "status";
    public static final String MESSAGE = "message";
    public static final String QUESTION = "question";
    public static final String ANSWER = "answer";
    public static final String TEXT_SOURCE = "textSource";
    public static final int MAX_QUOTE_CHARS = 8192;
    public static final int MAX_ANSWER_CHARS = 32768;
    public static final String PROMPT = "prompt";
    public static final String ORIGINAL = "original";
    public static final String RESULT = "result";
    public static final String ORIGINAL_BYTES = "originalBytes";
    public static final String RESULT_BYTES = "resultBytes";
    public static final String WINDOW = "window";
    public static final String ANSWER_COMPLETE = "answerComplete";
    public static final long CONNECT_TIMEOUT_MS = 10_000L;
    public static final long PROCESSING_TIMEOUT_MS = 5 * 60 * 1000L;
    public static final String VISIBLE = "visible";

    public static final int PREPARING = 0;
    public static final int PROCESSING = 1;
    public static final int READY = 2;
    public static final int SENDING = 3;
    public static final int SENT = 4;
    public static final int FAILED = 5;
    public static final int CLOSED = 6;

    public static final int MAX_PROMPT_CHARS = 2048;
    public static final int MAX_MESSAGE_CHARS = 256;
    public static final long MAX_IMAGE_BYTES = 16L * 1024 * 1024;
    public static final long MAX_SOURCE_PIXELS = 32_000_000L;
    public static final int MAX_SOURCE_EDGE = 16_384;
    public static final long MAX_PREVIEW_PIXELS = 2_000_000L;

    private QuoteXiaoweiProtocol() { }
}
