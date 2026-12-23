/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: stops when the app dies, counts no silence while paused, throws when it cannot start.
 */

package local.phone.recording.shell

import android.media.AudioRecord
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import local.phone.recording.IRecorderCallback
import local.phone.recording.plan.RecordingFailure
import local.phone.recording.plan.RecordingPlan
import local.phone.recording.shell.capture.IAudioCapture
import local.phone.recording.shell.encoding.AudioEncoder
import local.phone.recording.shell.processing.PcmProcessor
import local.phone.recording.shell.processing.RecordingClock
import local.phone.recording.RecorderLog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Owns the lifetime of one recording session, manage the recording state, and run the capture logic.
 *
 * On the app side, this may be referred as the "remote recording engine".
 */
class ShellRecordingEngine {

    companion object {
        /**
         * Translates native [AudioRecord.read] error codes into human-readable strings.
         */
        private fun parseAudioRecordError(errorCode: Int): String {
            return when (errorCode) {
                AudioRecord.ERROR_INVALID_OPERATION -> "ERROR_INVALID_OPERATION"
                AudioRecord.ERROR_BAD_VALUE -> "ERROR_BAD_VALUE"
                AudioRecord.ERROR_DEAD_OBJECT -> "ERROR_DEAD_OBJECT"
                AudioRecord.ERROR -> "ERROR (GENERIC)"
                else -> "UNKNOWN_ERROR ($errorCode)"
            } + " ($errorCode)"
        }
    }
    // Thread-safe flags for recording / paused state.
    private val recordingActive = AtomicBoolean(false)
    private val recordingPaused = AtomicBoolean(false)

    private var outputFile: ParcelFileDescriptor? = null
    private var currentPlan: RecordingPlan? = null

    private var primaryCapture: IAudioCapture<*>? = null
    private var secondaryCapture: IAudioCapture<*>? = null

    private var captureThread: Thread? = null
    private var encoderThread: Thread? = null
    /**
     * Shutdown hook to finalize the recording session if the shell process exits unexpectedly.
     * Prevents leaving a corrupted recording file.
     */
    private val shutdownHookThread = Thread({
        if (recordingActive.get()) {
            RecorderLog.w("Shell process died unexpectedly with an active recording session. Finalizing recording...")
            stop()
        }
    }, "ShellRecordingEngine-ShutdownHook")

    private var encoder: AudioEncoder? = null

    private var recordingCallback: IRecorderCallback? = null
    private val appDeath = IBinder.DeathRecipient {
        RecorderLog.w("The app died while recording. Finalizing the file...")
        stop()
    }

    // Make the pool size 2 second worth of audio frames (blocks). Calculation is in milliseconds.
    private val poolSize: Int = (2_000L / AudioConfig.BLOCK_DURATION_MS).toInt()
    private val emptyQueue = ArrayBlockingQueue<AudioFrame>(poolSize)
    private val readyQueue = ArrayBlockingQueue<AudioFrame>(poolSize)

    /**
     * Represents a single audio frame, containing the primary and secondary audio buffers.
     * @param hasSecondary Whether the frame should include a secondary buffer.
     */
    private class AudioFrame(hasSecondary: Boolean) {
        val primaryBuffer: ByteBuffer = ByteBuffer.allocateDirect(AudioConfig.BLOCK_SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        val secondaryBuffer: ByteBuffer? = if (hasSecondary) {
            ByteBuffer.allocateDirect(AudioConfig.BLOCK_SIZE_BYTES).order(ByteOrder.nativeOrder())
        } else null

        var primaryRead: Int = 0
        var secondaryRead: Int = 0
    }

    fun start(outputFile: ParcelFileDescriptor, plan: RecordingPlan, callback: IRecorderCallback) {
        synchronized(this) {
            if (!recordingActive.compareAndSet(false, true)) {
                throw IllegalStateException("A recording session is already active.")
            }

            try {
                this.recordingCallback = callback
                // The app is gone: finish the file, as nobody is left to ask for it.
                callback.asBinder().linkToDeath(appDeath, 0)
                this.outputFile = outputFile
                this.currentPlan = plan
                this.recordingPaused.set(false)

                RecorderLog.i(
                    "Recording session accepted. " +
                            "primary=${plan.primary}, " +
                            "secondary=${plan.secondary}, " +
                            "isAudioChannelSplitEnabled=${plan.isAudioChannelSplitEnabled}, " +
                            "codec=${plan.codec.key}, " +
                            "bitrate=${plan.bitrate}, poolSize=$poolSize"
                )

                // Pre-allocate the object pool
                emptyQueue.clear()
                readyQueue.clear()
                repeat(poolSize) {
                    emptyQueue.add(AudioFrame(hasSecondary = plan.secondary != null))
                }

                // We create the capture objects
                primaryCapture = plan.primary.createCapture()
                // Secondary capture is optional, so we only create it if the plan specifies a secondary source.
                secondaryCapture = plan.secondary?.createCapture()

                // Mono (1) or stereo (2) output channels.
                val outputChannelCount = if (plan.isAudioChannelSplitEnabled) 2 else 1
                encoder = AudioEncoder(
                    outputFileDescriptor = outputFile.fileDescriptor,
                    codec = plan.codec,
                    channelCount = outputChannelCount,
                    bitrate = plan.bitrate
                )


                // We start both captures before starting to process the audio.
                // For dual-source (secondary), this help avoid mis-aligned audio streams.
                primaryCapture!!.start()
                secondaryCapture?.start()

                encoderThread = thread(name = "ShellRecordingEngine-EncoderThread", isDaemon = true) {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND)
                    encoderLoop()
                }

                captureThread = thread(name = "ShellRecordingEngine-CaptureThread", isDaemon = true) {
                    // Set thread priority to reduce logging "RecordThread: buffer overflow" and audio glitches.
                    Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                    captureLoop()
                }

                // Register the shutdown hook to finalize the recording session if the shell process exits unexpectedly.
                attachShutdownHook()

                RecorderLog.i("Native audio capture started.")
            } catch (e: Throwable) { // Catch ALL (include low-level exceptions) that may occur.
                RecorderLog.e("Failed to start native recording session.", e)
                // Stop the recording session to clean up resources and reset the state.
                stop()
                // A type that binder carries over to the app.
                throw IllegalStateException(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun captureLoop() {
        val primary = checkNotNull(primaryCapture)
        val secondary = secondaryCapture

        // Trash buffers for shedding load when the encoder is backed up
        // NOTE: WE MUST use allocateDirect() here because AudioRecord.read(ByteBuffer) requires a direct buffer. Else read() will always return 0.
        val trashPrimaryBuffer = ByteBuffer.allocateDirect(AudioConfig.BLOCK_SIZE_BYTES).order(ByteOrder.nativeOrder())
        val trashSecondaryBuffer = secondary?.let { ByteBuffer.allocateDirect(AudioConfig.BLOCK_SIZE_BYTES).order(ByteOrder.nativeOrder()) }

        var consecutivePrimarySilentBlocks = 0L
        var consecutiveSecondarySilentBlocks = 0L
        var primarySilenceWarned = false
        var secondarySilenceWarned = false
        var hasCapturedNonSilentAudio = false
        var droppedFrames = 0L

        try {
            while (recordingActive.get()) {
                // Try to get a clean buffer. If null, the encoder is lagging.
                val frame = emptyQueue.poll(5, TimeUnit.MILLISECONDS)

                val pBuffer = frame?.primaryBuffer ?: trashPrimaryBuffer
                val sBuffer = frame?.secondaryBuffer ?: trashSecondaryBuffer

                // [Primary Capture]
                // Clear the buffers before each read to ensure we don't have leftover data from previous reads.
                pBuffer.clear()
                val primaryRead = primary.read(pBuffer, AudioConfig.BLOCK_SIZE_BYTES)
                if (primaryRead < 0) throw IllegalStateException("Primary audio capture failed: ${parseAudioRecordError(primaryRead)}")

                // We set the limit of the buffer to the number of bytes read, and reset the position to 0 so that the processor can read from the start of the buffer.
                if (primaryRead > 0) {
                    pBuffer.limit(primaryRead)
                    pBuffer.position(0)

                    if (isBufferSilent(pBuffer, primaryRead)) {
                        consecutivePrimarySilentBlocks++
                        if (consecutivePrimarySilentBlocks % AudioConfig.SILENCE_WARNING_INTERVAL_BLOCKS == 0L && !primarySilenceWarned) {
                            primarySilenceWarned = true
                            RecorderLog.w("Primary capture (${primary.plan}) has been silent for the last $consecutivePrimarySilentBlocks blocks. Was Silenced By Android? --> ${primary.isCaptureSilenced()}")
                        }
                    } else {
                        hasCapturedNonSilentAudio = true
                        if (primarySilenceWarned) {
                            RecorderLog.i("Primary capture (${primary.plan}) resumed audio after $consecutivePrimarySilentBlocks silent blocks.")
                            primarySilenceWarned = false
                        }
                        consecutivePrimarySilentBlocks = 0L
                    }
                }

                // [Secondary capture]
                var secondaryRead = 0
                if (secondary != null && sBuffer != null) {
                    sBuffer.clear()
                    secondaryRead = secondary.read(sBuffer, AudioConfig.BLOCK_SIZE_BYTES)

                    if (secondaryRead < 0) throw IllegalStateException("Secondary audio capture failed: ${parseAudioRecordError(secondaryRead)}")

                    if (secondaryRead > 0) {
                        sBuffer.limit(secondaryRead)
                        sBuffer.position(0)

                        if (isBufferSilent(sBuffer, secondaryRead)) {
                            consecutiveSecondarySilentBlocks++
                            if (consecutiveSecondarySilentBlocks % AudioConfig.SILENCE_WARNING_INTERVAL_BLOCKS == 0L && !secondarySilenceWarned) {
                                secondarySilenceWarned = true
                                RecorderLog.w("Secondary capture (${secondary.plan}) has been silent for the last $consecutiveSecondarySilentBlocks blocks. Was Silenced By Android? --> ${secondary.isCaptureSilenced()}")
                            }
                        } else {
                            hasCapturedNonSilentAudio = true
                            if (secondarySilenceWarned) {
                                RecorderLog.i("Secondary capture (${secondary.plan}) resumed audio after $consecutiveSecondarySilentBlocks silent blocks.")
                                secondarySilenceWarned = false
                            }
                            consecutiveSecondarySilentBlocks = 0L
                        }
                    }
                }

                // A call on hold is silent, which says nothing about the capture.
                if (recordingPaused.get()) {
                    consecutivePrimarySilentBlocks = 0L
                    consecutiveSecondarySilentBlocks = 0L
                }

                // If both capture have been silent for X amount of time, and we never captured any audio before they became silent, consider the session as failed.
                if (!hasCapturedNonSilentAudio) {
                    val primaryFailed = consecutivePrimarySilentBlocks >= AudioConfig.SILENCE_FAILURE_INTERVAL_BLOCKS
                    val secondaryFailed = secondary == null || consecutiveSecondarySilentBlocks >= AudioConfig.SILENCE_FAILURE_INTERVAL_BLOCKS
                    if (primaryFailed && secondaryFailed) {
                        RecorderLog.e("Both primary (${primary.plan}) and secondary (${secondary?.plan}) audio captures have been silent for over ${AudioConfig.SILENCE_FAILURE_INTERVAL_BLOCKS} blocks without ever capturing any audio. Stopping recording.")
                        reportFailure(RecordingFailure.CAPTURE_IS_SILENT)
                        stop()
                        return
                    }
                }

                // If we couldn't get a clean buffer from the pool, we drop the frame to prevent OS buffer overflow.
                if (frame == null) {
                    droppedFrames++
                    if (droppedFrames % 10 == 0L) RecorderLog.w("Encoder is lagging behind. Capture loop dropped $droppedFrames frames to prevent OS overflow.")
                    continue
                }

                // If paused, recycle the frame without processing/adding to queue as to not advance the recording clock.
                if (recordingPaused.get()) {
                    emptyQueue.put(frame)
                    continue
                }

                frame.primaryRead = primaryRead
                frame.secondaryRead = secondaryRead
                readyQueue.put(frame) // Send to encoder thread
            }
        } catch (t: Throwable) {
            // stop() ends the capture under a read that still waits: no failure.
            if (!recordingActive.get()) return
            RecorderLog.e("Audio capture loop failed.", t)
            reportFailure(RecordingFailure.CAPTURE_READ_FAILED)
            stop()
        }
    }

    private fun encoderLoop() {
        val plan = currentPlan ?: return
        val processor = PcmProcessor(plan)
        val clock = RecordingClock()

        val outputBuffer = ByteBuffer.allocateDirect(
            if (plan.isAudioChannelSplitEnabled) AudioConfig.STEREO_BLOCK_SIZE_BYTES else AudioConfig.BLOCK_SIZE_BYTES
        ).order(ByteOrder.nativeOrder())

        var blocksRead = 0L

        try {
            while (recordingActive.get() || !readyQueue.isEmpty()) {
                // Use poll with a timeout so it doesn't block forever if the session ends abruptly
                val frame = readyQueue.poll(100, TimeUnit.MILLISECONDS) ?: continue

                blocksRead++
                // Clear the output buffer before processing to ensure we don't have leftover data from previous processing.
                outputBuffer.clear()

                val processedBytes = processor.process(
                    primary = frame.primaryBuffer,
                    primaryBytes = frame.primaryRead,
                    secondary = frame.secondaryBuffer,
                    secondaryBytes = frame.secondaryRead,
                    output = outputBuffer
                )

                if (processedBytes <= 0) {
                    RecorderLog.w("Audio processing failed for frame $blocksRead, it returned $processedBytes. Skipping this frame.")
                    emptyQueue.put(frame)
                    continue
                }

                val presentationTimeUs = clock.currentPresentationTimeUs()
                // Mono (1) or stereo (2) output channels.
                val outputChannelCount = if (plan.isAudioChannelSplitEnabled) 2 else 1

                val outputFrameSize = outputChannelCount * AudioConfig.PCM_BYTES_PER_SAMPLE
                val frameCount = processedBytes / outputFrameSize

                // The processor has already written the processed PCM data into the output buffer, so we just need to flip it to prepare for reading.
                outputBuffer.flip()

                encoder?.encode(
                    pcm = outputBuffer,
                    presentationTimeUs = presentationTimeUs
                )

                clock.advance(frameCount.toLong())

                if (blocksRead % AudioConfig.LOG_INTERVAL_BLOCKS == 0L) {
                    RecorderLog.d("Audio encoding running. blocks=$blocksRead, ptsUs=$presentationTimeUs")
                }

                // Return buffer to pool
                emptyQueue.put(frame)
            }
        } catch (t: Throwable) {
            RecorderLog.e("Audio encoding loop failed.", t)
            reportFailure(RecordingFailure.CAPTURE_READ_FAILED)
            stop()
        }
    }

    private fun isBufferSilent(buffer: ByteBuffer, byteCount: Int): Boolean {
        val sampleCount = byteCount / AudioConfig.PCM_BYTES_PER_SAMPLE
        if (sampleCount <= 0) return true

        // Process each sample in the buffer / block.
        val baseOffset = buffer.position()
        for (i in 0 until sampleCount) {
            // We read the sample as a short (16-bit PCM) and convert it to an int for comparison.
            val sample = buffer.getShort(baseOffset + i * AudioConfig.PCM_BYTES_PER_SAMPLE).toInt()
            val absSample = if (sample == Int.MIN_VALUE) Int.MAX_VALUE else abs(sample)
            // As soon as we find audio in any sample, stop checking the block and return.
            if (absSample > AudioConfig.SILENCE_FAILURE_AMPLITUDE) {
                return false
            }
        }
        return true
    }

    fun pause() {
        synchronized(this) {
            if (!recordingActive.get()) {
                RecorderLog.w("pause() called without an active session.")
                return
            }

            if (!recordingPaused.compareAndSet(false, true)) {
                RecorderLog.d("pause() ignored because session is already paused.")
                return
            }

            RecorderLog.i("Native recording session paused.")
        }
    }

    fun resume() {
        synchronized(this) {
            if (!recordingActive.get()) {
                RecorderLog.w("resume() called without an active session.")
                return
            }

            if (!recordingPaused.compareAndSet(true, false)) {
                RecorderLog.d("resume() ignored because session is not paused.")
                return
            }

            RecorderLog.i("Native recording session resumed.")
        }
    }

    fun stop() {
        synchronized(this) {
            val isActive = recordingActive.compareAndSet(true, false)
            val hasResources = primaryCapture != null || secondaryCapture != null || encoder != null || outputFile != null

            if (!isActive && !hasResources) {
                RecorderLog.d("stop() called without an active session and without resources.")
                return
            } else if (!isActive && hasResources) {
                RecorderLog.w("stop() called without an active session, but resources are still allocated. Cleaning up resources.")
            }

            RecorderLog.i("Stopping native recording session...")

            /*
             * Stop the audio captures first so blocking read() calls can return on the captureThread loop.
             */
            runCatching {
                primaryCapture?.stop()
            }.onFailure {
                RecorderLog.w("Failed to stop primary audio capture.", it)
            }
            primaryCapture = null

            runCatching {
                secondaryCapture?.stop()
            }.onFailure {
                RecorderLog.w("Failed to stop secondary audio capture.", it)
            }
            secondaryCapture = null

            val cThread = captureThread
            if (cThread != null && cThread !== Thread.currentThread()) {
                runCatching {
                    // Wait for up to 2 seconds for the capture thread to finish processing read.
                    cThread.join(2_000L)
                }.onFailure {
                    RecorderLog.w("Failed waiting for capture thread shutdown.", it)
                }
            }
            captureThread = null

            val eThread = encoderThread
            if (eThread != null && eThread !== Thread.currentThread()) {
                runCatching {
                    eThread.join(4_000L)
                }.onFailure {
                    RecorderLog.w("Failed waiting for encoder thread shutdown.", it)
                }
            }
            encoderThread = null

            /*
             * At this point no more new PCM is being submitted to MediaCodec.
             * Now flush/finalize the encoder and close the output file descriptor.
             */
            runCatching {
                // Write the end-of-stream signal to the encoder and wait for it to finish.
                encoder?.finish()
            }.onFailure {
                RecorderLog.e("Failed to finalize audio encoder.", it)
            }

            runCatching {
                encoder?.release()
            }.onFailure {
                RecorderLog.w("Failed to release audio encoder.", it)
            }

            encoder = null
            currentPlan = null

            // We close the output file descriptor last, after the encoder has been finalized and released.
            runCatching {
                outputFile?.close()
            }.onFailure {
                RecorderLog.w("Failed to close recording output descriptor.", it)
            }

            outputFile = null
            runCatching { recordingCallback?.asBinder()?.unlinkToDeath(appDeath, 0) }
            recordingCallback = null
            recordingPaused.set(false)
            detachShutdownHook()

            RecorderLog.i("Native recording session stopped.")
        }
    }

    /**
     * Register [shutdownHookThread] from the current VM/process.
     */
    private fun attachShutdownHook() {
        runCatching {
            Runtime.getRuntime().addShutdownHook(shutdownHookThread)
        }.onFailure {
            RecorderLog.w("Failed to attach the recording shutdown hook. An unexpected process death may leave a corrupted file.", it)
        }
    }

    /**
     * Unregister [shutdownHookThread] from the current VM/process.
     *
     * @returns true if the hook was previously registered and is now successfully removed, false otherwise, including for errors.
     */
    private fun detachShutdownHook(): Boolean {
        return runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHookThread) }.getOrDefault(false)
    }

    /**
     * Reports a recording failure to the registered callback, if any.
     *
     * @param error The [RecordingFailure] to report.
     */
    private fun reportFailure(error: RecordingFailure) {
        runCatching {
            recordingCallback?.onRecordingFailure(error)
        }.onFailure {
            RecorderLog.w("Failed to deliver recording failure callback.", it)
        }
    }
}
