"""Integration wiring regression without Android: every runtime save uses the warning-aware path."""
from pathlib import Path
import unittest

class BookmarkWiringTests(unittest.TestCase):
    def test_periodic_and_pause_writes_use_shared_writer(self):
        source = (Path(__file__).resolve().parents[1] / 'app/src/main/java/com/grokplayer/player/PlayerEngine.kt').read_text()
        periodic = source.split('private fun saveBookmarkAsync', 1)[1].split('private suspend fun writeBookmark', 1)[0]
        writer = source.split('private suspend fun writeBookmark', 1)[1].split('private fun publishIdentity', 1)[0]
        self.assertIn('writeBookmark(key, position, duration)', periodic)
        self.assertNotIn('repository.saveBookmark', periodic)
        self.assertIn('persistBookmarkWithRecovery', writer)
        self.assertIn('bookmarkRecoveryWarning = true', writer)
        self.assertEqual(source.count('repository.saveBookmark('), 1)

class DeferredPlaybackWiringTests(unittest.TestCase):
    def test_owner_pause_and_stop_guard_actual_preparation_path(self):
        source = (Path(__file__).resolve().parents[1] / 'app/src/main/java/com/grokplayer/player/PlayerEngine.kt').read_text()
        preparation = source.split('private fun preparePlayback',1)[1].split('fun applyPrefs',1)[0]
        self.assertIn('requests.mayStart(request, ownsPlayback(), released)', preparation)
        for name, next_name in [('pause', 'stop'), ('stop', 'next')]:
            method = source.split('override fun '+name+'()',1)[1].split('override fun '+next_name+'()',1)[0]
            self.assertIn('requests.next()', method)
            self.assertIn('playbackJob?.cancel()', method)

if __name__ == '__main__': unittest.main()
