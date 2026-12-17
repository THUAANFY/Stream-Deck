using System;
using System.Threading;
using System.Linq;
using UsbDeck.VolumeHelper;

class MediaPlatformLifetimeTests
{
    [MTAThread]
    static int Main()
    {
        using (var platform = new WindowsMediaPlatform())
        {
            try
            {
                if (!platform.Initialize().Wait(8000))
                {
                    Console.WriteLine("WINDOWS_MEDIA_UNAVAILABLE: initialization still pending");
                    return 77;
                }
                for (int index = 0; index < 25; index++)
                {
                    platform.Current();
                    platform.Sessions();
                    Thread.Sleep(200);
                }
                Console.WriteLine("MANAGER_REQUESTS=" + platform.ManagerRequests);
                if (platform.ManagerRequests != 1)
                    throw new Exception("Polling/session refresh must reuse the initialized manager");
                var before = platform.Sessions();
                var unique = before.GroupBy(session => session.Source).Where(group => group.Count() == 1)
                    .ToDictionary(group => group.Key, group => group.First().Identity);
                platform.RefreshAfterControl();
                var deadline = DateTime.UtcNow.AddSeconds(6);
                while (platform.ManagerRequests != 2 && DateTime.UtcNow < deadline) Thread.Sleep(20);
                if (platform.ManagerRequests != 2) throw new Exception("Accepted control must renew the stale connection once");
                for (int index = 0; index < 10; index++) { platform.Current(); platform.Sessions(); Thread.Sleep(100); }
                if (platform.ManagerRequests != 2) throw new Exception("Recovery must not recreate the manager on every poll");
                foreach (var session in platform.Sessions()) {
                    object identity;
                    if (unique.TryGetValue(session.Source, out identity) && !Object.ReferenceEquals(identity, session.Identity))
                        throw new Exception("Renewal changed the identity of the same unique application session");
                }
                Console.WriteLine("CONTROL_RECOVERY_REQUESTS=2");
                Console.WriteLine("MEDIA_LIFETIME_PASS");
                return 0;
            }
            catch (AggregateException error)
            {
                Console.WriteLine("WINDOWS_MEDIA_UNAVAILABLE: " + error.GetBaseException().Message);
                return 77;
            }
        }
    }
}
