package com.servoy.eclipse.debug.script;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.eclipse.core.resources.IFile;
import org.eclipse.dltk.javascript.typeinference.IValueCollectionReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * SVY-21451: items that are still being built are only visible to the thread that builds them, and only reach the shared cache when the
 * outermost lookup of that thread is done (so another thread never merges a collection that is still being filled).
 */
class ValueCollectionCacheTest
{
	private static final long TIMEOUT_SECONDS = 10;

	private ValueCollectionCache cache;
	private ExecutorService otherThread;
	private IFile fileA;
	private IFile fileB;
	private IFile fileC;

	@BeforeEach
	void setUp()
	{
		cache = new ValueCollectionCache();
		otherThread = Executors.newSingleThreadExecutor();
		fileA = Mockito.mock(IFile.class);
		fileB = Mockito.mock(IFile.class);
		fileC = Mockito.mock(IFile.class);
	}

	@AfterEach
	void tearDown()
	{
		otherThread.shutdownNow();
	}

	private static ValueCollectionCacheItem item(IFile... files)
	{
		return new ValueCollectionCacheItem(Set.of(files), Mockito.mock(IValueCollectionReference.class));
	}

	/** Runs the call on the other thread (which has its own, initially empty, pending map) and returns its result. */
	private <T> T onOtherThread(Callable<T> call) throws Exception
	{
		return otherThread.submit(call).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
	}

	@Nested
	class PendingVisibility
	{
		@Test
		@DisplayName("a pending item is returned on the thread that put it and is not visible on another thread")
		void pendingIsThreadConfined() throws Exception
		{
			ValueCollectionCacheItem pending = item(fileA);

			cache.putPending(fileA, pending);

			assertAll(
				() -> assertSame(pending, cache.get(fileA), "the same thread must see its own pending item (recursion)"),
				() -> assertNull(onOtherThread(() -> cache.get(fileA)), "another thread must not see an item that is still being built"));
		}

		@Test
		@DisplayName("a pending item is not visible to another thread while the first thread is still busy, and is after publishPending")
		void visibleToOtherThreadOnlyAfterPublish() throws Exception
		{
			ValueCollectionCacheItem pending = item(fileA);
			CountDownLatch putDone = new CountDownLatch(1);
			CountDownLatch otherChecked = new CountDownLatch(1);

			Future<?> builder = otherThread.submit(() -> {
				cache.putPending(fileA, pending);
				putDone.countDown();
				otherChecked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
				cache.publishPending();
				return null;
			});

			putDone.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			ValueCollectionCacheItem whileBuilding = cache.get(fileA);
			otherChecked.countDown();
			builder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

			assertAll(
				() -> assertNull(whileBuilding, "the item must not be visible while the other thread is still building it"),
				() -> assertSame(pending, cache.get(fileA), "after publishPending the item must be visible to every thread"));
		}

		@Test
		@DisplayName("publishPending only publishes the pending items of the calling thread")
		void publishOnlyPublishesOwnPending() throws Exception
		{
			ValueCollectionCacheItem mine = item(fileA);
			ValueCollectionCacheItem theirs = item(fileB);

			cache.putPending(fileA, mine);
			onOtherThread(() -> {
				cache.putPending(fileB, theirs);
				return null;
			});
			cache.publishPending();

			assertAll(
				() -> assertSame(mine, onOtherThread(() -> cache.get(fileA)), "the item of the publishing thread is published"),
				() -> assertNull(cache.get(fileB), "the pending item of the other thread must stay invisible here"));
		}

		@Test
		@DisplayName("after publishPending the pending map is empty, so a later discardPending does not touch the published items")
		void publishEmptiesPending()
		{
			ValueCollectionCacheItem pending = item(fileA);
			cache.putPending(fileA, pending);

			cache.publishPending();
			cache.discardPending();

			assertSame(pending, cache.get(fileA), "the published item must survive a later discardPending");
		}

		@Test
		@DisplayName("a pending item shadows the shared item of the same file on its own thread only")
		void pendingShadowsShared() throws Exception
		{
			ValueCollectionCacheItem published = item(fileA);
			ValueCollectionCacheItem rebuilding = item(fileA);
			cache.putPending(fileA, published);
			cache.publishPending();

			cache.putPending(fileA, rebuilding);

			assertAll(
				() -> assertSame(rebuilding, cache.get(fileA), "the builder must see its partial item (recursion)"),
				() -> assertSame(published, onOtherThread(() -> cache.get(fileA)), "other threads keep seeing the complete published item"));
		}
	}

	@Nested
	class FailedOutermostCall
	{
		@Test
		@DisplayName("discardPending removes the pending items without publishing them")
		void discardDoesNotPublish() throws Exception
		{
			cache.putPending(fileA, item(fileA));
			cache.putPending(fileB, item(fileB));

			cache.discardPending();

			assertAll(
				() -> assertNull(cache.get(fileA), "discarded on the own thread"),
				() -> assertNull(cache.get(fileB), "discarded on the own thread"),
				() -> assertNull(onOtherThread(() -> cache.get(fileA)), "nothing may have been published"),
				() -> assertNull(onOtherThread(() -> cache.get(fileB)), "nothing may have been published"));
		}

		@Test
		@DisplayName("publishPending after a discardPending publishes nothing")
		void publishAfterDiscardPublishesNothing() throws Exception
		{
			cache.putPending(fileA, item(fileA));
			cache.discardPending();

			cache.publishPending();

			assertNull(onOtherThread(() -> cache.get(fileA)));
		}
	}

	@Nested
	class Invalidate
	{
		@Test
		@DisplayName("invalidate removes the shared item of the resource and the shared items that depend on it, and keeps the others")
		void invalidateShared() throws Exception
		{
			ValueCollectionCacheItem a = item(fileA);
			ValueCollectionCacheItem dependsOnA = item(fileA, fileB);
			ValueCollectionCacheItem unrelated = item(fileC);
			cache.putPending(fileA, a);
			cache.putPending(fileB, dependsOnA);
			cache.putPending(fileC, unrelated);
			cache.publishPending();

			cache.invalidate(fileA);

			assertAll(
				() -> assertNull(cache.get(fileA), "the invalidated resource"),
				() -> assertNull(cache.get(fileB), "an item that depends on the invalidated resource"),
				() -> assertSame(unrelated, cache.get(fileC), "an item that does not depend on it"));
		}

		@Test
		@DisplayName("invalidate also removes the pending items of the calling thread")
		void invalidatePending()
		{
			ValueCollectionCacheItem a = item(fileA);
			ValueCollectionCacheItem dependsOnA = item(fileA, fileB);
			ValueCollectionCacheItem unrelated = item(fileC);
			cache.putPending(fileA, a);
			cache.putPending(fileB, dependsOnA);
			cache.putPending(fileC, unrelated);

			cache.invalidate(fileA);

			assertAll(
				() -> assertNull(cache.get(fileA)),
				() -> assertNull(cache.get(fileB)),
				() -> assertSame(unrelated, cache.get(fileC)));
		}

		@Test
		@DisplayName("an invalidated pending item is not published")
		void invalidatedPendingIsNotPublished() throws Exception
		{
			cache.putPending(fileA, item(fileA));
			cache.invalidate(fileA);

			cache.publishPending();

			assertNull(onOtherThread(() -> cache.get(fileA)));
		}
	}

	@Nested
	class Clear
	{
		@Test
		@DisplayName("clear empties the shared items")
		void clearEmptiesShared() throws Exception
		{
			cache.putPending(fileA, item(fileA));
			cache.putPending(fileB, item(fileB));
			cache.publishPending();

			cache.clear();

			assertAll(
				() -> assertNull(cache.get(fileA)),
				() -> assertNull(cache.get(fileB)),
				() -> assertNull(onOtherThread(() -> cache.get(fileA))));
		}
	}
}
