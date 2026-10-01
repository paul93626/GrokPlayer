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

if __name__ == '__main__': unittest.main()
