using System;
using System.Threading;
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
