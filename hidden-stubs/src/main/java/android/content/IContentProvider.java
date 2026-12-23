/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: compile-time only, as in the original.
 */

package android.content;

import android.os.IInterface;

/**
 * A compile-time stub to expose the hidden {@link android.content.IContentProvider} type.
 * <p>
 * This empty interface satisfies the compiler type-checking requirements.
 * <p>
 * During build, this stub is stripped out of the final APK, at runtime, the Android classloader prioritizes framework classes,
 * it will see that {@link android.content.IContentProvider} was used and use the real OS implementation (hidden interface in Android SDK).
 */
public interface IContentProvider extends IInterface
{

}
