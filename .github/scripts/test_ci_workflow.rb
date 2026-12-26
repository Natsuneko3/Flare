require 'yaml'
require 'set'
require 'open3'
require 'tmpdir'

root = ARGV.fetch(0, File.expand_path('../..', __dir__))
load_yaml = YAML.respond_to?(:unsafe_load_file) ? YAML.method(:unsafe_load_file) : YAML.method(:load_file)
workflow = load_yaml.call(File.join(root, '.github/workflows/android.yml'))
jobs = workflow.fetch('jobs')

def check(condition, message)
  raise message unless condition
end

def commands(job)
  job.fetch('steps').map { |step| step['run'] || step.dig('with', 'script') }.compact.join("\n")
end

android_jobs = %w[build-android build-fdroid]
builds = android_jobs
check(jobs.keys.to_set == (builds + %w[lint upload publish-google-play]).to_set, 'CI jobs changed without preserving the validation graph')
builds.each do |id|
  check(Array(jobs.fetch(id).fetch('needs')) == ['lint'], "#{id} must start after the fast lint gate")
  %w[push pull_request].each do |event|
    check(jobs.fetch(id).fetch('if').include?("github.event_name == '#{event}'"), "Automatic #{event} builds must include #{id}")
  end
end
dispatches = {
  'all' => builds,
  'android' => %w[build-android],
  'fdroid' => %w[build-fdroid],
  'google-play' => [],
}
triggers = workflow['on'] || workflow[true]
%w[push pull_request].each do |event|
  check(triggers.dig(event, 'branches') == %w[master release develop], "#{event} must automatically validate the maintained branches")
end
check(triggers.dig('push', 'tags') == ['**', '!plugin-sdk-v*', '!android-v*'], 'Skip SDK tags and locally published APK tags')
check(triggers.dig('push', 'paths-ignore') == ['**.md', '**.yml'], 'Branch pushes must retain the existing documentation and YAML exclusions')
check(triggers.dig('workflow_dispatch', 'inputs', 'target', 'options').to_set == dispatches.keys.to_set, 'Every supported dispatch target must be selectable')
dispatches.each do |target, expected|
  selected = builds.select { |id| jobs.fetch(id).fetch('if').scan(/inputs\.target == '([^']+)'/).flatten.include?(target) }
  check(selected.to_set == expected.to_set, "The #{target} dispatch must preserve its platform checks")
end
groups = builds.map do |id|
  concurrency = jobs.fetch(id).fetch('concurrency')
  group = concurrency.fetch('group')
  check(group.include?('${{ github.workflow }}-${{ github.ref }}-job-') && !group.include?('github.job'), "#{id} must deduplicate runs of the same platform and ref")
  check(concurrency.fetch('cancel-in-progress') == "${{ !startsWith(github.ref, 'refs/tags/') }}", "#{id} must cancel obsolete branch builds without canceling release jobs")
  group
end
check(groups.uniq.size == builds.size, 'Independent platforms must not cancel each other')

other_workflows = %w[static plugin-sdk dependabot].to_h do |name|
  [name, load_yaml.call(File.join(root, ".github/workflows/#{name}.yml"))]
end
other_triggers = other_workflows.transform_values { |config| config['on'] || config[true] }
check(other_triggers.dig('static', 'push', 'branches') == ['master'], 'static must automatically run on master')
check(other_triggers.dig('plugin-sdk', 'pull_request', 'paths') == ['feature/plugin/sdk/**', 'README.md', 'LICENSE', '.github/workflows/plugin-sdk.yml'], 'SDK changes must automatically validate on pull requests')
check(other_triggers.dig('plugin-sdk', 'push', 'tags') == ['plugin-sdk-v*'], 'SDK releases must retain their own tag trigger')
check(other_workflows.dig('plugin-sdk', 'jobs', 'publish', 'if') == "github.event_name == 'push' && startsWith(github.ref, 'refs/tags/plugin-sdk-v')", 'SDK PRs and manual validations must not publish to npm')
%w[static plugin-sdk].each do |name|
  check(other_triggers.fetch(name).key?('workflow_dispatch'), "#{name} must retain manual dispatch")
end
check(other_workflows.dig('dependabot', 'jobs', 'dependabot', 'if') == "github.event.pull_request.user.login == 'dependabot[bot]' && github.repository == 'flaresocialapp/Flare'", 'Dependabot automation must target the migrated repository')

check(jobs.fetch('upload').fetch('needs').to_set == (builds + ['lint']).to_set, 'Publishing must wait for every validation job')
official_repository = "github.repository == 'flaresocialapp/Flare'"
check(jobs.fetch('upload').fetch('if') == "#{official_repository} && startsWith(github.ref, 'refs/tags/')", 'Official publishing must remain repository-restricted and tag-only')
android_jobs.each do |id|
  steps = jobs.fetch(id).fetch('steps')
  release = steps.find { |step| step.fetch('run', '').include?(':app:assembleRelease') }
  debug = steps.find { |step| step.fetch('run', '').include?(':app:assembleDebug') }
  check(release && release['if'] == official_repository, "#{id} must not require the fork's private release signer in CI")
  check(debug && debug['if'] == "github.repository != 'flaresocialapp/Flare'", "#{id} must retain Android compilation on forks")
  %w[:app:check :app:lint].each do |task|
    check(debug.fetch('run').include?(task), "#{id} fork validation must retain #{task}")
  end
end
android_steps = jobs.fetch('build-android').fetch('steps')
check(android_steps.find { |step| step['name'] == 'Apply Signing' }.fetch('if') == official_repository, 'Only the official build may apply CI release credentials')
['Prepare Android store bundle', 'Upload Android store bundle'].each do |name|
  check(android_steps.find { |step| step['name'] == name }.fetch('if') == "#{official_repository} && startsWith(github.ref, 'refs/tags/')", 'Fork validation must not try to upload an official store bundle')
end
publishers = jobs.select { |_, job| job.fetch('steps').any? { |step| step.fetch('uses', '').start_with?('r0adkll/upload-google-play@') } }
check(publishers.keys.to_set == %w[upload publish-google-play].to_set, 'Only tag releases and the explicit manual target may publish to Google Play')

play = jobs.fetch('publish-google-play')
check(play.fetch('if') == "#{official_repository} && github.event_name == 'workflow_dispatch' && inputs.target == 'google-play'", 'Manual Google Play publishing must require the official repository and an explicit target')
check(Array(play.fetch('needs')) == ['lint'], 'Manual Google Play publishing must pass lint without waiting for other platforms')
check(play.dig('env', 'BUILD_NUMBER') == '${{ github.run_number }}', 'Manual Google Play builds must retain the Android release run counter')
check(!play.fetch('env').key?('BUILD_VERSION'), 'Manual Google Play builds must use fdroid.properties instead of a branch name')
check(workflow.dig('concurrency', 'cancel-in-progress') == "${{ inputs.target != 'google-play' }}", 'Manual Google Play publishing must not be canceled by a newer run')
check(workflow.dig('concurrency', 'group').include?("inputs.target == 'google-play' && github.run_id || github.ref"), 'Manual Google Play workflows must not replace each other in the pending queue')
check(play.fetch('concurrency') == jobs.fetch('upload').fetch('concurrency') && play.dig('concurrency', 'cancel-in-progress') == false, 'Tag and manual Google Play publishing must serialize edits without cancellation')
check(play.dig('concurrency', 'queue') == 'max', 'Multiple waiting Google Play uploads must queue instead of replacing a pending tag release')
play_commands = commands(play)
%w[jvmTest testAndroidHostTest :app:check :app:lint :app:bundleRelease].each do |task|
  check(play_commands.include?(task), "Manual Google Play publishing must retain #{task}")
end
android_regressions = jobs.fetch('build-android').fetch('steps').find { |step| step.fetch('uses', '').start_with?('reactivecircus/android-emulator-runner@') }
check(play.fetch('steps').include?(android_regressions), 'Manual Google Play publishing must retain Android UI regressions')
publish = jobs.fetch('upload').fetch('steps').find { |step| step.fetch('uses', '').start_with?('r0adkll/upload-google-play@') }
check(play.fetch('steps').last == publish && publish.dig('with', 'track') == 'internal', 'Manual Google Play publishing must reuse the internal-track release configuration')

credentials = play.fetch('steps').find { |step| step.dig('env', 'SERVICE_ACCOUNT_JSON') }
required_secrets = %w[ALIAS KEY_PASSWORD KEY_STORE_PASSWORD SIGNING_KEY GOOGLE_SERVICES SERVICE_ACCOUNT_JSON]
check(credentials && credentials.fetch('env').keys.to_set == required_secrets.to_set, 'Manual Google Play builds must provide signing, Firebase, and upload credentials')
Dir.mktmpdir('flare-google-play-credentials') do |fixture|
  Dir.mkdir(File.join(fixture, '.github'))
  signer = File.join(fixture, '.github/apply_signing.sh')
  File.write(signer, "#!/bin/sh\ntouch signing-applied\n")
  File.chmod(0755, signer)
  marker = File.join(fixture, 'signing-applied')
  env = required_secrets.to_h { |name| [name, 'test-credential'] }
  _, _, status = Open3.capture3(env, 'bash', '-e', '-c', credentials.fetch('run'), chdir: fixture)
  check(status.success? && File.exist?(marker), 'Complete Google Play credentials must reach the signing step')
  File.delete(marker)
  required_secrets.each do |name|
    stdout, _, status = Open3.capture3(env.merge(name => ''), 'bash', '-e', '-c', credentials.fetch('run'), chdir: fixture)
    check(!status.success? && stdout.include?("#{name} is not set") && !File.exist?(marker), "Missing #{name} must fail before signing or building a fallback variant")
  end
end

android_emulator_script = android_regressions.dig('with', 'script').to_s
emulator_lines = android_emulator_script.lines.map(&:strip).reject(&:empty?)
check(
  emulator_lines.size == 1 && emulator_lines.first == 'bash .github/scripts/run_android_ui_regressions.sh',
  'android-emulator-runner must invoke .github/scripts/run_android_ui_regressions.sh as a single line'
)
emulator_lines.each do |line|
  _, _, status = Open3.capture3('sh', '-n', '-c', line)
  check(status.success?, "Each android-emulator-runner script line must be valid under sh -c: #{line}")
end

android_script_path = File.join(root, '.github/scripts/run_android_ui_regressions.sh')
check(File.exist?(android_script_path) && File.executable?(android_script_path), 'Android UI regression wrapper script must exist and be executable')
_, _, bash_syntax_status = Open3.capture3('bash', '-n', android_script_path)
check(bash_syntax_status.success?, 'Android UI regression wrapper script must pass bash -n')
android_script = File.read(android_script_path)

Dir.mktmpdir('flare-android-ui-regressions') do |fixture|
  gradlew = File.join(fixture, 'gradlew')
  log_file = File.join(fixture, 'invocations.log')
  stop_file = File.join(fixture, 'stop.log')
  File.write(gradlew, <<~SH)
    #!/usr/bin/env bash
    set -eu
    if [ "${1:-}" = "--stop" ]; then
      echo "stop" >> "#{stop_file}"
      exit 0
    fi
    echo "$1" >> "#{log_file}"
    if [ "${FAIL_APP:-0}" = "1" ] && [ "$1" = ":app:connectedDebugAndroidTest" ]; then
      mkdir -p "#{fixture}/app/build/outputs/androidTest-results/debug"
      cat > "#{fixture}/app/build/outputs/androidTest-results/debug/TEST-fake.xml" <<'XML'
    <testsuite name="FakeSuite" tests="1" failures="1">
      <testcase classname="dev.dimension.flare.FakeTest" name="fakeCase">
        <failure message="boom">stack</failure>
      </testcase>
    </testsuite>
    XML
      exit 1
    fi
  SH
  File.chmod(0755, gradlew)

  stdout, _, fail_status = Open3.capture3({ 'FAIL_APP' => '1' }, 'bash', android_script_path, chdir: fixture)
  check(!fail_status.success?, 'Android UI regression wrapper must exit non-zero when tests fail')
  check(stdout.include?('::error::dev.dimension.flare.FakeTest.fakeCase: boom'), 'Android UI regression wrapper must emit ::error:: annotation on failure')
  check(File.exist?(stop_file) && File.read(stop_file).include?('stop'), 'Android UI regression wrapper must stop Gradle daemon on failure')

  File.delete(log_file)
  File.delete(stop_file)
  _, _, ok_status = Open3.capture3({ 'FAIL_APP' => '0' }, 'bash', android_script_path, chdir: fixture)
  check(ok_status.success?, 'Android UI regression wrapper must exit zero when tests succeed')
  check(
    File.read(log_file).lines.map(&:strip) == %w[:app:connectedDebugAndroidTest :compose-ui:connectedAndroidDeviceTest],
    'Android UI regression wrapper must run :app before :compose-ui on success'
  )
  check(File.exist?(stop_file) && File.read(stop_file).include?('stop'), 'Android UI regression wrapper must stop Gradle daemon on success')
end

android = commands(jobs.fetch('build-android'))
classes = android_script.match(/-Pandroid\.testInstrumentationRunnerArguments\.class=([^\s]+)/)[1].split(',')
expected_classes = %w[
  dev.dimension.flare.ui.component.GlassControlsTest
  dev.dimension.flare.ui.screen.settings.ProxySettingsContentTest
  dev.dimension.flare.ui.screen.settings.PluginManagementMenuTest
  dev.dimension.flare.ui.screen.settings.PluginExtensionScreenTest
  dev.dimension.flare.common.WebViewProxyTest
  dev.dimension.flare.ui.screen.gallery.GalleryDetailScreenTest
  dev.dimension.flare.ui.screen.media.ImageTranslationErrorDialogTest
  dev.dimension.flare.ui.screen.media.ImageLoadingIndicatorTest
  dev.dimension.flare.ui.component.status.PostAppearanceTest#profileTabsStaySelectedWhenTheLastPageIsRemoved
]
check(classes.to_set == expected_classes.to_set, 'The combined Android invocation must select the expected regressions')
check(android_script.scan(':app:connectedDebugAndroidTest').size == 1, 'App Android regressions must use one instrumentation invocation')
playback = android_script.lines.find { |line| line.include?(':compose-ui:connectedAndroidDeviceTest') }
check(playback&.include?('-Pandroid.testInstrumentationRunnerArguments.class=dev.dimension.flare.ui.component.SurfaceBindingManagerTest'), 'Android CI must run the playback foreground regression in its owning module')
%w[jvmTest testAndroidHostTest].each do |task|
  check(android.include?(task), "Android CI must run #{task}")
end
regression_reports = android_steps.find { |step| step.dig("with", "name") == "android-ui-regression-reports" }
check(regression_reports && regression_reports["if"] == "failure() && steps.android-ui-regressions.outcome == 'failure'", "Android instrumentation reports must survive regression failures")

release = load_yaml.call(File.join(root, '.github/workflows/android-apk-release.yml'))
check((release['on'] || release[true]).keys == ['workflow_dispatch'], 'APK publishing must require explicit dispatch')
release_jobs = release.fetch('jobs')
check(release_jobs.keys.to_set == %w[plan android publish].to_set, 'Only Android can be released')
check(release_jobs.dig('plan', 'if') == "github.repository == 'Natsuneko3/Flare' && github.ref == 'refs/heads/master'", 'Only the fork master may plan a release')
check(Array(release_jobs.dig('android', 'needs')) == ['plan'], 'Build the reserved Android version')
check(release_jobs.dig('publish', 'needs').to_set == %w[plan android].to_set, 'Verify the APK before publication')
downloads = release_jobs.dig('publish', 'steps').select { |step| step.fetch('uses', '').start_with?('actions/download-artifact@') }
check(downloads.map { |step| step.dig('with', 'name') } == ['android-update'], 'Only publish the Android artifact')

puts 'Android CI and manual APK release contracts passed'
