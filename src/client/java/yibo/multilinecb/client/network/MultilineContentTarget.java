package yibo.multilinecb.client.network;

/** Implemented by the open command-block screen to accept contents fetched from the server. */
public interface MultilineContentTarget {
    void multilinecb$applyRemoteContent(String content, boolean passthrough);
}
