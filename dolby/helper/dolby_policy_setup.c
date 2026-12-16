/*
 * dolby_policy_setup - 开机把杜比立体声音频策略 bind-mount 到 /vendor/etc 上的同名文件。
 *
 * 背景（详见 dev-notes/audit-dolby.md）：
 *   - 本机 stock MTK 音频 HAL 的 audio policy 配置（/vendor/etc/audio_policy_configuration_
 *     a2dp_offload_enable_cg_enable.xml）把 primary / deep_buffer / Speaker 声明为 4 声道
 *     (AUDIO_CHANNEL_OUT_QUAD)；而 vendor 的杜比 DAP 效果（libswdapaidl.so）只接受 stereo 输入，
 *     在 4 声道主输出上初始化失败（"Input channel configuration 0x33 is not supported"）。
 *   - 我们的 Lineage audioserver 没有 Lenovo/MTK 针对杜比的 audioflinger 补丁，因此需要让
 *     primary/deep_buffer 输出运行在 stereo。stock 的全部 policy 变体都是 4 声道，且由 vendor
 *     HAL 按属性选择文件名，/system/etc 无法覆盖 /vendor/etc 同名文件。
 *   - 因此：在 /system_ext/etc/dolby/ 放一份改好的 stereo 策略，init 在 on early-boot 时
 *     （早于 on boot 的 class_start hal/core）以 root 运行本 helper（/system_ext/bin/dolby_policy_setup），
 *     用 bind mount 覆盖 /vendor/etc 下的同名文件（不改 /vendor 分区内容，重启即恢复原样）。
 *
 * SELinux：运行域 dolby_policy_setup（device/lenovo/TB711FU/sepolicy_ext/dolby_policy_setup.te），
 * 由 /system_ext/etc/init/dolby_policy.rc 的 service dolby_policy_setup 定义。
 * 仅做 mount --bind（MS_BIND），需要 CAP_SYS_ADMIN + 对目标文件 vendor_configs_file 的 mounton。
 */
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <unistd.h>

#define SRC "/system_ext/etc/dolby/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml"
#define DST "/vendor/etc/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml"

static void klog(const char *msg) {
    int fd = open("/dev/kmsg", O_WRONLY | O_CLOEXEC);
    if (fd >= 0) {
        char buf[384];
        int n = snprintf(buf, sizeof(buf), "dolby_policy_setup: %s\n", msg);
        if (n > 0) {
            ssize_t ignored = write(fd, buf, (size_t) n);
            (void) ignored;
        }
        close(fd);
    }
}

static void klog_errno(const char *what) {
    char buf[384];
    snprintf(buf, sizeof(buf), "%s failed: errno=%d (%s)", what, errno, strerror(errno));
    klog(buf);
}

int main(int argc, char **argv) {
    struct stat st;

    if (stat(SRC, &st) != 0) {
        klog_errno("stat source " SRC);
        return 0; /* 源文件不存在时不阻塞开机 */
    }
    if (stat(DST, &st) != 0) {
        klog_errno("stat target " DST);
        return 0;
    }

    /* 幂等：如果已经 bind 过（重复 exec_start），先忽略失败继续尝试 */
    if (mount(SRC, DST, NULL, MS_BIND, NULL) != 0) {
        klog_errno("mount --bind");
        return 1;
    }
    klog("bind mount OK: stereo audio policy overlayed onto " DST);
    return 0;
}
