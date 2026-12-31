import importlib.util
import os
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('agent', 'tools/release-notes-agent.py')
agent = importlib.util.module_from_spec(spec)
spec.loader.exec_module(agent)

resolver_spec = importlib.util.spec_from_file_location('resolver', 'tools/resolve-release-version.py')
resolver = importlib.util.module_from_spec(resolver_spec)
resolver_spec.loader.exec_module(resolver)

class ReleaseNotesTest(unittest.TestCase):
    def test_manual_notes_never_call_api(self):
        with patch.dict(os.environ, {'RELEASE_NOTES': '- 新增 唱片控件'}, clear=True), patch.object(agent, 'git') as git:
            self.assertEqual('- 新增 唱片控件', agent.generate())
            git.assert_not_called()

    def test_missing_key_fails_explicitly(self):
        with patch.dict(os.environ, {'GENERATE_NOTES': 'true'}, clear=True), patch.object(agent, 'git', side_effect=['vpreview-5.0', '新增 更新检查']):
            with self.assertRaisesRegex(SystemExit, 'DEEPSEEK_API_KEY'):
                agent.generate()

    def test_empty_changes_are_not_invented(self):
        with patch.dict(os.environ, {'GENERATE_NOTES': 'true'}, clear=True), patch.object(agent, 'git', side_effect=['vpreview-5.0', '']):
            with self.assertRaisesRegex(SystemExit, '没有提交'):
                agent.generate()

    def test_auto_notes_use_commit_subjects_without_api(self):
        with patch.dict(os.environ, {'AUTO_NOTES': 'true'}, clear=True), \
             patch.object(agent, 'git', side_effect=['vpreview-7.4', 'feat(cache): 新增左滑删除\nfix: 修复重试']) as git:
            self.assertEqual('- 新增 左滑删除\n- 修复 重试', agent.generate())
            git.assert_called_with('log', '--no-merges', '--format=%s', 'vpreview-7.4..HEAD')

    def test_auto_notes_reject_empty_changes(self):
        with patch.dict(os.environ, {'AUTO_NOTES': 'true'}, clear=True), \
             patch.object(agent, 'git', side_effect=['vpreview-7.4', '']):
            with self.assertRaisesRegex(SystemExit, '没有提交'):
                agent.generate()

    def test_first_stable_is_1_0_0_even_after_previews(self):
        self.assertEqual('1.0.0', resolver.resolve('', []))
        self.assertEqual('1.0.0', resolver.resolve('', ['vpreview-7.44', 'vpreview-7.99']))

    def test_next_stable_increments_and_carries(self):
        self.assertEqual('1.0.1', resolver.resolve('', ['v1.0.0', 'vpreview-7.44']))
        # 按数值比较，不按字符串：1.0.10 比 1.0.9 新。
        self.assertEqual('1.0.11', resolver.resolve('', ['v1.0.9', 'v1.0.10']))
        self.assertEqual('1.1.0', resolver.resolve('', ['v1.0.99']))
        self.assertEqual('2.0.0', resolver.resolve('', ['v1.99.99']))

    def test_manual_version_wins(self):
        self.assertEqual('1.2.0', resolver.resolve('1.2.0', ['v1.0.4']))
        self.assertEqual('preview-7.50', resolver.resolve('preview-7.50', ['v1.0.4']))

if __name__ == '__main__':
    unittest.main()
